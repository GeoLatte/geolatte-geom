package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Arc;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Chain;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Junction;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.SnappedArcs;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.LonLatGrid;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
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

    // ---- arcs between junctions -----------------------------------------------------------------------------------

    private static Junction crossingOf(NVector[] e, NVector[] f) {
        return new Junction(EllipsoidConstructions.crossingVector(e[0], e[1], f[0], f[1]));
    }

    // the four arcs of two crossing edges
    private static List<Arc> cross(NVector[] e, NVector[] f, Junction j) {
        return Arrays.asList(new Arc(e[0], e[1], null, j), new Arc(e[0], e[1], j, null),
                new Arc(f[0], f[1], null, j), new Arc(f[0], f[1], j, null));
    }

    @Test
    public void arcsThatEndAtACrossingShareItsSite() {
        NVector[] e = line(0, 0, 10, 10), f = line(0, 10, 10, 0);
        Junction j = crossingOf(e, f);
        SnappedArcs snapped = GeographicSnapRounder.snapArcs(cross(e, f, j), Collections.emptyList(),
                Collections.singletonList(j));
        for (int[] chain : snapped.chains) assertEquals(2, chain.length);
        int site = snapped.chains[0][1];
        assertEquals(site, snapped.chains[1][0]);
        assertEquals(site, snapped.chains[2][1]);
        assertEquals(site, snapped.chains[3][0]);
        // a junction that is a point has the same site
        assertEquals(site, snapped.junctionSites[0]);
        NVector x = snapped.sites.get(site);
        assertEquals(LonLatGrid.snap(EllipsoidConstructions.crossing(e[0], e[1], f[0], f[1])), x);
        assertTrue(EllipsoidPredicates.compareEdgeDistance(x, e[0], e[1], SIN2_RHO) <= 0);
        assertTrue(EllipsoidPredicates.compareEdgeDistance(x, f[0], f[1], SIN2_RHO) <= 0);
        // the vertices are their own sites
        assertEquals(e[0], snapped.sites.get(snapped.chains[0][0]));
        assertEquals(f[1], snapped.sites.get(snapped.chains[3][1]));
    }

    private static BigDecimal[] exact(NVector v) {
        BigDecimal r = new BigDecimal(v.getR());
        return new BigDecimal[]{r.multiply(new BigDecimal(v.getC())), r.multiply(new BigDecimal(v.getS())),
                new BigDecimal(v.getZ())};
    }

    private static BigDecimal dot(BigDecimal[] u, BigDecimal[] v) {
        return u[0].multiply(v[0]).add(u[1].multiply(v[1])).add(u[2].multiply(v[2]));
    }

    private static BigDecimal[] cross(BigDecimal[] u, BigDecimal[] v) {
        return new BigDecimal[]{u[1].multiply(v[2]).subtract(u[2].multiply(v[1])),
                u[2].multiply(v[0]).subtract(u[0].multiply(v[2])), u[0].multiply(v[1]).subtract(u[1].multiply(v[0]))};
    }

    /**
     * The arcs at a junction end at its owner: the site nearest to the exact crossing point, which need not be the
     * site that was constructed for it. Here the crossings lie about halfway between two grid positions on the
     * equator, which are sites too; the owner is compared with exact rational arithmetic.
     */
    @Test
    public void theNearestSiteOwnsAJunction() {
        double ulp = Math.ulp(100.0);
        NVector[] e = line(99, 0, 101, 0);
        List<NVector> grid = new ArrayList<>();
        for (int k = -6; k <= 6; k++) grid.add(g(100 + k * ulp, 0));
        int cases = 0, notTheCandidate = 0;
        for (int i = -4; i <= 4; i++) {
            for (int k = -4; k <= 4; k++) {
                for (double lat : new double[]{1, 1.5, 2.5, 7}) {
                    NVector[] f = {g(100 + i * ulp, -1), g(100 + k * ulp, lat)};
                    Junction j = crossingOf(e, f);
                    SnappedArcs snapped = GeographicSnapRounder.snapArcs(cross(e, f, j), grid,
                            Collections.emptyList());
                    int site = snapped.chains[0][snapped.chains[0].length - 1];
                    assertEquals(site, snapped.chains[1][0]);
                    assertEquals(site, snapped.chains[2][snapped.chains[2].length - 1]);
                    assertEquals(site, snapped.chains[3][0]);
                    NVector owner = snapped.sites.get(site);
                    // the exact crossing point, on the side of the equator edge
                    BigDecimal[] x = cross(cross(exact(e[0]), exact(e[1])), cross(exact(f[0]), exact(f[1])));
                    if (dot(x, exact(e[0])).signum() < 0) for (int c = 0; c < 3; c++) x[c] = x[c].negate();
                    NVector nearest = null;
                    BigDecimal best = null, bestNorm = null;
                    List<NVector> candidates = new ArrayList<>(grid);
                    candidates.add(owner);
                    for (NVector p : candidates) {
                        BigDecimal[] pe = exact(p);
                        BigDecimal d = dot(x, pe), norm = dot(pe, pe);
                        assertTrue(d.signum() > 0);
                        // (x.p)^2 / |p|^2 is largest for the nearest
                        if (best == null || d.multiply(d).multiply(bestNorm).compareTo(best.multiply(best)
                                .multiply(norm)) > 0) {
                            best = d;
                            bestNorm = norm;
                            nearest = p;
                        }
                    }
                    assertEquals(nearest, owner);
                    NVector candidate = LonLatGrid.snap(EllipsoidConstructions.round(j.x));
                    if (!candidate.equals(owner)) notTheCandidate++;
                    cases++;
                }
            }
        }
        assertEquals(324, cases);
        assertTrue("owners that are not the constructed site: " + notTheCandidate, notTheCandidate > 0);
    }

    @Test
    public void anArcBetweenJunctionsWithOneOwnerCollapses() {
        double ulp = Math.ulp(100.0);
        NVector[] e = line(99, 0, 101, 0);
        // crossings at 100 and at a quarter of the grid spacing beyond it
        NVector[] f1 = line(100, -1, 100, 1), f2 = {g(100, -1), g(100 + ulp, 3)};
        Junction j1 = crossingOf(e, f1), j2 = crossingOf(e, f2);
        List<Arc> arcs = Arrays.asList(new Arc(e[0], e[1], null, j1), new Arc(e[0], e[1], j1, j2),
                new Arc(e[0], e[1], j2, null));
        SnappedArcs snapped = GeographicSnapRounder.snapArcs(arcs, Collections.emptyList(), Collections.emptyList());
        assertEquals(1, snapped.chains[1].length);
        int site = snapped.chains[1][0];
        assertEquals(g(100, 0), snapped.sites.get(site));
        assertEquals(site, snapped.chains[0][1]);
        assertEquals(site, snapped.chains[2][0]);
    }

    /**
     * An arc of nearly a half turn that ends at a junction: the owner of the junction can lie beyond it, and with
     * it the sites near the arc span a half turn or more. The arc is cut a quarter turn from its start.
     */
    @Test
    public void anArcOfNearlyAHalfTurnToAJunctionIsCutInTwo() {
        NVector[] e = line(-179.951, 0, 0.04900000000000659, 0);
        NVector[] f = line(0.04, -1, 0.04, 1);
        Junction j = crossingOf(e, f);
        List<Arc> arcs = Arrays.asList(new Arc(e[0], e[1], null, j), new Arc(e[0], e[1], j, null));
        SnappedArcs snapped = GeographicSnapRounder.snapArcs(arcs, Collections.emptyList(), Collections.emptyList());
        int[] chain = snapped.chains[0];
        assertEquals(3, chain.length);
        assertEquals(e[0], snapped.sites.get(chain[0]));
        assertTrue(EllipsoidPredicates.compareDistance(g(-89.951, 0), snapped.sites.get(chain[1]), SIN2_RHO) <= 0);
        assertTrue(EllipsoidPredicates.compareDistance(g(0.04, 0), snapped.sites.get(chain[2]), SIN2_RHO) <= 0);
        // the short arc on the same edge is not cut
        assertEquals(2, snapped.chains[1].length);
        // an arc between two junctions that is a quarter turn long or more is cut a quarter turn from its start
        NVector[] h = line(-100, -1, -100, 1);
        Junction k = crossingOf(e, h);
        arcs = Collections.singletonList(new Arc(e[0], e[1], k, j));
        snapped = GeographicSnapRounder.snapArcs(arcs, Collections.emptyList(), Collections.emptyList());
        chain = snapped.chains[0];
        assertEquals(3, chain.length);
        assertTrue(EllipsoidPredicates.compareDistance(g(-100, 0), snapped.sites.get(chain[0]), SIN2_RHO) <= 0);
        assertTrue(EllipsoidPredicates.compareDistance(g(-10, 0), snapped.sites.get(chain[1]), SIN2_RHO) <= 0);
        assertTrue(EllipsoidPredicates.compareDistance(g(0.04, 0), snapped.sites.get(chain[2]), SIN2_RHO) <= 0);
        // nothing but the arc counts: with the start of the edge elsewhere, the result is the same
        NVector[] e2 = line(-150, 0, 0.04900000000000659, 0);
        Junction k2 = crossingOf(e2, h), j2 = crossingOf(e2, f);
        SnappedArcs other = GeographicSnapRounder.snapArcs(Collections.singletonList(new Arc(e2[0], e2[1], k2, j2)),
                Collections.emptyList(), Collections.emptyList());
        assertEquals(3, other.chains[0].length);
        for (int i = 0; i < 3; i++) {
            assertEquals(snapped.sites.get(chain[i]), other.sites.get(other.chains[0][i]));
        }
    }

    /**
     * The check of the output rejects edges that meet in their interior, also consecutive edges that fold back on
     * a meridian, the equator or another great ellipse, where their common vertex and their other ends are on it; it
     * accepts edges that meet in a common vertex or along a common edge.
     */
    @Test
    public void checkRejectsEdgesThatMeetInTheirInterior() {
        // consecutive edges of one chain
        assertRejected(line(0, 0, 2, 0, 1, 0));
        assertRejected(line(10, -1, 10, 2, 10, 1));
        // off the axes: a + b is on the arc from a to b
        NVector a = new NVector(0.25, 0.25, 0.25), b = new NVector(0.25, 0.5, 0.75), ab = new NVector(0.5, 0.75, 1);
        assertRejected(new NVector[]{a, b, ab});
        assertAccepted(new NVector[]{a, ab, b});
        // lines of constant slope in degrees are not on one great ellipse: they meet only in their common vertex
        assertAccepted(line(5, 5, 6, 6, 7, 7, 6.5, 6.5));
        assertAccepted(line(0, 0, 1, 0, 2, 0));
        assertAccepted(line(10, -1, 10, 1, 10, 2));
        assertAccepted(line(0, 0, 1, 0, 1, 1, 0, 1, 0, 0));
        // edges of two chains: a common vertex with the other end on the other edge, a crossing, a common edge
        assertRejected(line(0, 0, 2, 0), line(2, 0, 1, 0));
        assertRejected(line(0, 0, 2, 0), line(0, 0, 1, 0));
        assertRejected(line(0, -1, 0, 1), line(-1, 0, 1, 0));
        assertAccepted(line(0, 0, 1, 0), line(1, 0, 0, 0));
        assertAccepted(line(0, 0, 1, 0, 2, 0), line(1, 0, 1, 1));
    }

    private static List<Chain> chains(NVector[]... vertices) {
        List<Chain> result = new ArrayList<>();
        for (NVector[] vs : vertices) result.add(new Chain(vs, new int[vs.length], new int[vs.length]));
        return result;
    }

    private static void assertRejected(NVector[]... vertices) {
        try {
            GeographicSnapRounder.check(chains(vertices));
            fail("accepted " + Arrays.deepToString(vertices));
        } catch (IllegalStateException expected) {
            // edges that meet in their interior
        }
    }

    private static void assertAccepted(NVector[]... vertices) {
        GeographicSnapRounder.check(chains(vertices));
    }
}
