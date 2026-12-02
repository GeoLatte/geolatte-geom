package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Chain;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.cga.geographic.GeographicSnapRounder.SIN2_DEVIATION;
import static org.geolatte.geom.cga.geographic.GeographicSnapRounder.SIN2_RHO;
import static org.junit.Assert.*;

public class GeographicSnapRounderTest {

    // the snap radius in degrees
    private static final double RHO_DEG = Math.toDegrees(1e-15);

    private static NVector g(double lon, double lat) {
        return NVector.of(lon, lat);
    }

    private static NVector[] line(double... lonLat) {
        NVector[] vs = new NVector[lonLat.length / 2];
        for (int i = 0; i < vs.length; i++) vs[i] = g(lonLat[2 * i], lonLat[2 * i + 1]);
        return vs;
    }

    private static List<Chain> snapChecked(List<NVector[]> input) {
        List<Chain> output = GeographicSnapRounder.snap(input);
        checkProperties(input, output);
        return output;
    }

    @Test
    public void inputWithoutContactsIsUnchanged() {
        List<NVector[]> input = Arrays.asList(
                line(0, 0, 10, 0, 10, 10, 0, 10, 0, 0),
                line(20, 0, 30, 0, 30, 10, 20, 10, 20, 0),
                line(-170, 80, 170, 80, 0, 85),
                // touching in a shared vertex is not a crossing
                line(10, 10, 20, 0));
        List<Chain> output = snapChecked(input);
        for (int k = 0; k < input.size(); k++) {
            assertArrayEquals(input.get(k), output.get(k).vertices);
            for (int i = 0; i < output.get(k).size() - 1; i++) assertEquals(i, output.get(k).origin[i]);
        }
        assertEquals(0, GeographicSnapRounder.anchorCount(input));
    }

    @Test
    public void crossingEdgesShareTheirCrossingSite() {
        List<NVector[]> input = Arrays.asList(line(0, 0, 10, 10), line(0, 10, 10, 0));
        List<Chain> output = snapChecked(input);
        assertEquals(3, output.get(0).size());
        assertEquals(3, output.get(1).size());
        NVector x = output.get(0).vertices[1];
        assertSame(x, output.get(1).vertices[1]);
        assertTrue(x.hasLonLat());
        assertEquals(5, x.getLon(), 1e-9);
        assertArrayEquals(new int[]{0, 0, 0}, output.get(0).origin);
    }

    @Test
    public void edgesThroughThePoleAndAcrossTheAntimeridian() {
        List<NVector[]> input = Arrays.asList(
                line(0, 80, 180, 80), line(90, 80, -90, 80), line(45, 80, -135, 80),
                line(170, -10, -170, 10), line(170, 10, -170, -10), line(180, -20, 180, 20));
        List<Chain> output = snapChecked(input);
        // the three edges over the pole cross there
        NVector pole = output.get(0).vertices[1];
        assertEquals(90, pole.getLat(), 0);
        assertTrue(EllipsoidPredicates.samePosition(pole, output.get(1).vertices[1]));
        assertTrue(EllipsoidPredicates.samePosition(pole, output.get(2).vertices[1]));
        // and the three edges at the antimeridian cross at (180, 0)
        NVector x = output.get(3).vertices[1];
        assertEquals(0, x.getLat(), 1e-12);
        assertEquals(3, output.get(5).size());
    }

    @Test
    public void aSiteBelowAShortChordGetsAnAnchor() {
        // b and c lie 0.99 rho above the equator edge, so the edge snaps to them; the chord between them rises to
        // 1.05 rho at lon 30, above q at 1.02 rho, which is no candidate. Without an anchor, the edge from q to the
        // north would cross the snapped edge.
        double h = 0.99 * RHO_DEG;
        List<NVector[]> input = Arrays.asList(
                line(0, 0, 60, 0),
                line(10, h, 10, 1),
                line(50, h, 50, 1),
                line(30, 1.02 * RHO_DEG, 30, 1));
        List<Chain> output = snapChecked(input);
        assertTrue(GeographicSnapRounder.anchorCount(input) > 0);
        NVector[] e = output.get(0).vertices;
        assertTrue(e.length >= 5);
        assertSame(input.get(1)[0], e[1]);
        assertSame(input.get(2)[0], e[e.length - 2]);
    }

    @Test
    public void aLongChordThatDeviatesTooMuchGetsAnAnchor() {
        // b and c 0.99 rho above a 100 degree edge, 80 degrees apart: the chord between them rises to 1.29 rho
        double h = 0.99 * RHO_DEG;
        List<NVector[]> input = Arrays.asList(
                line(0, 0, 100, 0),
                line(10, h, 10, 1),
                line(90, h, 90, 1));
        List<Chain> output = snapChecked(input);
        assertTrue(GeographicSnapRounder.anchorCount(input) > 0);
        assertTrue(output.get(0).size() >= 5);
    }

    @Test
    public void nearlyParallelEdgesCollapse() {
        for (double offset : new double[]{1e-16, 1e-15, 1e-14, 1e-13}) {
            double o = Math.toDegrees(offset);
            List<NVector[]> input = Arrays.asList(
                    line(0, 0, 40, 0, 40, 10),
                    line(5, o, 35, o),
                    line(5, -o, 35, 2 * o),
                    line(20, -1, 20, 1),
                    line(10, 3 * o, 30, -3 * o));
            snapChecked(input);
        }
    }

    @Test
    public void pencilsOfEdges() {
        Random random = new Random(7);
        for (int run = 0; run < 20; run++) {
            List<NVector[]> input = new ArrayList<>();
            double cx = -180 + 360 * random.nextDouble(), cy = -80 + 160 * random.nextDouble();
            for (int i = 0; i < 12; i++) {
                double angle = Math.PI * random.nextDouble();
                double dx = 5 * Math.cos(angle), dy = 5 * Math.sin(angle);
                double jitter = Math.toDegrees(1e-15) * (random.nextDouble() - 0.5) * 8;
                input.add(line(wrap(cx - dx), clampLat(cy - dy + jitter), wrap(cx + dx), clampLat(cy + dy)));
            }
            snapChecked(input);
        }
    }

    @Test
    public void randomPolygonsWithManyCrossings() {
        Random random = new Random(11);
        for (int run = 0; run < 10; run++) {
            List<NVector[]> input = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                double cx = 20 * random.nextDouble(), cy = 20 * random.nextDouble();
                int n = 20;
                NVector[] ring = new NVector[n + 1];
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n, r = 5 + 5 * random.nextDouble();
                    ring[i] = g(cx + r * Math.cos(a), cy + r * Math.sin(a));
                }
                ring[n] = ring[0];
                input.add(ring);
            }
            snapChecked(input);
        }
    }

    private static double wrap(double lon) {
        return lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon;
    }

    private static double clampLat(double lat) {
        return Math.max(-89, Math.min(89, lat));
    }

    // ---------------------------------------------------------------------------------------------------------

    /**
     * Checks the guarantees of the snap rounding exactly:
     * <ul>
     *   <li>output edges meet only in shared vertices or along shared edges;</li>
     *   <li>every output vertex is a grid position, and the input vertices are kept;</li>
     *   <li>every output vertex lies within rho of its input edge, and every chord within kappa rho;</li>
     *   <li>every output vertex keeps its side relative to every input edge whose snapped edge does not contain
     *   it, at its azimuth.</li>
     * </ul>
     */
    static void checkProperties(List<NVector[]> input, List<Chain> output) {
        List<NVector[]> vs = new ArrayList<>();
        for (Chain c : output) vs.add(c.vertices);
        new EdgeContacts(vs).find((a, i, b, j, kind) -> {
            NVector p = vs.get(a)[i], q = vs.get(a)[i + 1], r = vs.get(b)[j], s = vs.get(b)[j + 1];
            if (kind == SegmentIntersection.CROSSING) fail("crossing output edges");
            if (kind == SegmentIntersection.TOUCHING) {
                assertTrue("touching in an interior point", same(p, r) || same(p, s) || same(q, r) || same(q, s));
            }
            if (kind == SegmentIntersection.OVERLAPPING) {
                assertTrue("partial overlap", (same(p, r) && same(q, s)) || (same(p, s) && same(q, r)));
            }
            return false;
        });
        List<NVector> sites = new ArrayList<>();
        for (int k = 0; k < output.size(); k++) {
            NVector[] in = input.get(k);
            Chain c = output.get(k);
            assertSame(in[0], c.vertices[0]);
            assertSame(in[in.length - 1], c.vertices[c.size() - 1]);
            int next = 0;
            for (int j = 0; j < c.size(); j++) {
                NVector v = c.vertices[j];
                assertTrue(v.hasLonLat());
                if (next < in.length && v == in[next]) next++;
                sites.add(v);
                int o = c.origin[j];
                NVector a = in[o], d = in[o + 1];
                assertTrue(EllipsoidPredicates.compareEdgeDistance(v, a, d, SIN2_RHO) <= 0);
                if (j + 1 < c.size()) {
                    int o2 = c.origin[j + 1];
                    // a chord lies on one input edge, except at an input vertex where the next edge starts
                    assertTrue(o2 == o || (o2 == o + 1 && c.vertices[j + 1] == in[o2]));
                    assertFalse(SnapPredicates.chordExceeds(a, d, v, c.vertices[j + 1], SIN2_DEVIATION));
                }
            }
            assertEquals("the input vertices are kept in order", in.length, next);
        }
        // sides
        for (int k = 0; k < output.size(); k++) {
            NVector[] in = input.get(k);
            Chain c = output.get(k);
            for (int j = 0; j + 1 < c.size(); j++) {
                int o = c.origin[j];
                NVector a = in[o], d = in[o + 1], b = c.vertices[j], e = c.vertices[j + 1];
                for (NVector q : sites) {
                    if (same(q, b) || same(q, e)) continue;
                    if (EllipsoidPredicates.compareEdgeDistance(q, a, d, 1e-24) > 0) continue;
                    if (EllipsoidPredicates.compareAlong(a, d, b, q) >= 0
                            || EllipsoidPredicates.compareAlong(a, d, q, e) >= 0) {
                        continue;
                    }
                    int side = EllipsoidPredicates.orientation(a, d, q);
                    assertNotEquals("a site on an input edge is a vertex of its snapped edge", 0, side);
                    assertEquals("a site changed sides: " + q, side, EllipsoidPredicates.orientation(b, e, q));
                }
            }
        }
    }

    private static boolean same(NVector p, NVector q) {
        return EllipsoidPredicates.samePosition(p, q);
    }
}
