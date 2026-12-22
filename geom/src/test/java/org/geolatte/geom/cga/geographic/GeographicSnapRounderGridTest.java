package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Arc;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.Junction;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.SnapGrid;
import org.geolatte.geom.cga.geographic.GeographicSnapRounder.SnappedArcs;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.Assert.*;

/**
 * Snap rounding of arcs to fixed grids of longitudes and latitudes ({@code docs/geographic-fixed-grid.md}, &sect;4
 * and &sect;11): specific configurations, and random arrangements on several grids with the exact property checks of
 * {@link #check}.
 */
public class GeographicSnapRounderGridTest {

    private static final int RUNS = Integer.getInteger("snapgrid.runs", 20);

    private static NVector g(double lon, double lat) {
        return NVector.of(lon, lat);
    }

    private static FixedLonLatGrid grid(String size) {
        return FixedLonLatGrid.of(new BigDecimal(size));
    }

    private static SnappedArcs snap(FixedLonLatGrid grid, List<Arc> arcs, List<NVector> points) {
        SnappedArcs out = GeographicSnapRounder.snapArcs(arcs, points, Collections.emptyList(),
                SnapGrid.fixed(grid));
        check(grid, arcs, points, out);
        return out;
    }

    private static Arc arc(NVector a, NVector d) {
        return new Arc(a, d, null, null);
    }

    private static NVector site(SnappedArcs out, int[] chain, int i) {
        return out.sites.get(chain[i < 0 ? chain.length + i : i]);
    }

    private static void assertSamePosition(NVector expected, NVector actual) {
        assertTrue(expected + " != " + actual, EllipsoidPredicates.samePosition(expected, actual));
    }

    // ---------------------------------------------------------------------------------------------------------

    /**
     * Input on the grid, without contacts and without vertices within &rho; of other arcs, is returned unchanged.
     */
    @Test
    public void inputOnTheGridIsUnchanged() {
        FixedLonLatGrid grid = grid("1e-3");
        NVector a = g(4.001, 50.002), b = g(4.011, 50.002), c = g(4.011, 50.012), p = g(4.03, 50.03);
        List<Arc> arcs = Arrays.asList(arc(a, b), arc(b, c), arc(c, a));
        SnappedArcs out = snap(grid, arcs, Collections.singletonList(p));
        NVector[][] ends = {{a, b}, {b, c}, {c, a}};
        for (int i = 0; i < 3; i++) {
            assertEquals(2, out.chains[i].length);
            assertSame(ends[i][0], site(out, out.chains[i], 0));
            assertSame(ends[i][1], site(out, out.chains[i], -1));
        }
        assertSame(p, out.sites.get(out.pointSites[0]));
    }

    /**
     * A vertex of the grid within &rho; of another arc: the arc snaps onto it, and both stay on the grid.
     */
    @Test
    public void anArcSnapsOntoANodeWithinRho() {
        FixedLonLatGrid grid = grid("1");
        NVector a = g(0, 0), d = g(10, 1), v = g(5, 0);
        SnappedArcs out = snap(grid, Arrays.asList(arc(a, d), arc(v, g(5, -5))), Collections.emptyList());
        int[] chain = out.chains[0];
        assertEquals(3, chain.length);
        assertSame(a, site(out, chain, 0));
        assertSame(v, site(out, chain, 1));
        assertSame(d, site(out, chain, 2));
    }

    @Test
    public void verticesAndPointsMoveToTheirNodes() {
        FixedLonLatGrid grid = grid("0.25");
        NVector a = g(10.1, 20.1), d = g(11.3, 20.4), p = g(12.2, 0.1);
        SnappedArcs out = snap(grid, Collections.singletonList(arc(a, d)), Arrays.asList(p, g(11.3, 20.4)));
        int[] chain = out.chains[0];
        assertEquals(2, chain.length);
        assertSamePosition(g(10, 20), site(out, chain, 0));
        assertSamePosition(g(11.25, 20.5), site(out, chain, 1));
        assertSamePosition(g(12.25, 0), out.sites.get(out.pointSites[0]));
        // a point at the position of a vertex has the same owner
        assertEquals(chain[1], out.pointSites[1]);
    }

    /**
     * A vertex moves to its owner, the nearest site, which need not be the node it rounds to (decision D2). Near
     * (0.45, 60.4997) the node (0, 61) is nearer than (0, 60), because the parallels converge.
     */
    @Test
    public void aVertexMovesToTheNearestSite() {
        FixedLonLatGrid grid = grid("1");
        NVector v = g(0.45, 60.4997), own = g(0, 60), other = g(0, 61), d = g(5, 62);
        assertSamePosition(own, grid.snap(v));
        assertTrue(EllipsoidPredicates.compareDistances(v, other, own) < 0);
        // without the other node as a site, the vertex moves to its own node
        SnappedArcs out = snap(grid, Collections.singletonList(arc(v, d)), Collections.emptyList());
        assertSamePosition(own, site(out, out.chains[0], 0));
        // with it, to the other node
        out = snap(grid, Collections.singletonList(arc(v, d)), Collections.singletonList(other));
        assertSame(other, site(out, out.chains[0], 0));
        assertEquals(out.pointSites[0], out.chains[0][0]);
    }

    /**
     * An arc of nearly a half turn is cut a quarter turn from its start if an end is not a node; between two nodes
     * it is not cut.
     */
    @Test
    public void longArcsAreCutUnlessBothEndsAreNodes() {
        FixedLonLatGrid grid = grid("0.25");
        NVector a = g(-179.9, 0), d = g(0.05, 0);
        SnappedArcs out = snap(grid, Collections.singletonList(arc(a, d)), Collections.emptyList());
        int[] chain = out.chains[0];
        assertEquals(3, chain.length);
        assertSamePosition(g(180, 0), site(out, chain, 0));
        // the node of the quarter point (-89.9, 0)
        assertSamePosition(g(-90, 0), site(out, chain, 1));
        assertSamePosition(g(0, 0), site(out, chain, 2));
        // between two nodes
        NVector b = g(-179.75, 0), e = g(0, 0.25);
        out = snap(grid, Collections.singletonList(arc(b, e)), Collections.emptyList());
        assertEquals(2, out.chains[0].length);
        assertSame(b, site(out, out.chains[0], 0));
        assertSame(e, site(out, out.chains[0], 1));
    }

    /**
     * A chord that deviates more than &kappa;&rho; gets an anchor, which is a node: b and c lie 0.99 &rho; above an
     * edge of 88 degrees whose ends are not nodes, 80 degrees apart, and the chord between them rises to 1.29 &rho;.
     * (An edge of a quarter turn or more would be cut, and the node of its quarter point would replace c.)
     */
    @Test
    public void aLongChordThatDeviatesTooMuchGetsAnAnchor() {
        FixedLonLatGrid grid = grid("0.01");
        NVector a = g(0, -0.00658), d = g(88, -0.00658), b = g(4, 0), c = g(84, 0);
        List<Arc> arcs = Arrays.asList(arc(a, d), arc(b, g(4, 1)), arc(c, g(84, 1)));
        SnappedArcs out = snap(grid, arcs, Collections.emptyList());
        assertTrue(out.anchors > 0);
        int[] chain = out.chains[0];
        assertTrue(chain.length >= 5);
        assertSamePosition(g(0, -0.01), site(out, chain, 0));
        assertSame(b, site(out, chain, 1));
        assertSame(c, site(out, chain, -2));
        assertSamePosition(g(88, -0.01), site(out, chain, -1));
    }

    @Test
    public void aPolygonSmallerThanACellCollapses() {
        FixedLonLatGrid grid = grid("0.1");
        NVector a = g(0.31, 0.31), b = g(0.33, 0.31), c = g(0.32, 0.33);
        SnappedArcs out = snap(grid, Arrays.asList(arc(a, b), arc(b, c), arc(c, a)), Collections.emptyList());
        for (int[] chain : out.chains) {
            assertEquals(1, chain.length);
            assertSamePosition(g(0.3, 0.3), site(out, chain, 0));
        }
    }

    @Test
    public void polesAndTheAntimeridian() {
        FixedLonLatGrid grid = grid("0.5");
        NVector a = g(-180, 10), b = g(179.9, 0.1), c = g(-179.9, -0.2), pole = g(45, 90), p = g(-180, -90);
        SnappedArcs out = snap(grid, Arrays.asList(arc(a, b), arc(b, c), arc(a, pole)), Collections.singletonList(p));
        // -180 is not a node: the vertex moves to the node with longitude 180
        NVector first = site(out, out.chains[0], 0);
        assertSamePosition(a, first);
        assertEquals(180, first.getLon(), 0);
        assertSamePosition(g(-180, 0), site(out, out.chains[1], 0));
        assertEquals(180, site(out, out.chains[1], 0).getLon(), 0);
        assertSamePosition(g(180, 0), site(out, out.chains[1], -1));
        // the poles have longitude 0
        NVector north = site(out, out.chains[2], -1);
        assertEquals(0, Double.compare(0.0, north.getLon()));
        assertEquals(90, north.getLat(), 0);
        NVector south = out.sites.get(out.pointSites[0]);
        assertEquals(0, Double.compare(0.0, south.getLon()));
        assertEquals(-90, south.getLat(), 0);
    }

    /**
     * Crossing edges on a grid: the arcs at the crossing end at the owner of the junction, a node.
     */
    @Test
    public void arcsThatEndAtACrossingShareItsNode() {
        FixedLonLatGrid grid = grid("1e-7");
        NVector[] e = {g(4.00000013, 50.00000021), g(4.00001017, 50.00001049)};
        NVector[] f = {g(4.00000041, 50.00001093), g(4.00001071, 50.00000017)};
        Junction j = new Junction(EllipsoidConstructions.crossingVector(e[0], e[1], f[0], f[1]));
        List<Arc> arcs = Arrays.asList(new Arc(e[0], e[1], null, j), new Arc(e[0], e[1], j, null),
                new Arc(f[0], f[1], null, j), new Arc(f[0], f[1], j, null));
        SnappedArcs out = GeographicSnapRounder.snapArcs(arcs, Collections.emptyList(), Collections.singletonList(j),
                SnapGrid.fixed(grid));
        check(grid, arcs, Collections.emptyList(), out);
        int site = out.chains[0][out.chains[0].length - 1];
        assertEquals(site, out.chains[1][0]);
        assertEquals(site, out.chains[2][out.chains[2].length - 1]);
        assertEquals(site, out.chains[3][0]);
        assertEquals(site, out.junctionSites[0]);
        assertTrue(grid.isNode(out.sites.get(site)));
    }

    // ---------------------------------------------------------------------------------------------------------
    // random arrangements
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Random polylines and rings whose vertices are not on the grid, split at their crossings into arcs, and random
     * points, in a region of some tens of cells: the output satisfies the checks of {@link #check}. The same input
     * on the double grid satisfies them too.
     */
    @Test
    public void randomArrangements() {
        SplittableRandom rnd = new SplittableRandom(17);
        int arrangements = 0, collapsed = 0, moved = 0, anchors = 0;
        for (String size : new String[]{"1", "0.25", "1e-3", "1e-7", "1e-10"}) {
            FixedLonLatGrid grid = grid(size);
            double cell = Double.parseDouble(size);
            for (int run = 0; run < RUNS; run++) {
                double lon = rnd.nextDouble(-180, 180), lat = rnd.nextDouble(-70, 70);
                double extent = cell * rnd.nextDouble(2, 40);
                if (run % 5 == 0) lat = 90 - extent * rnd.nextDouble(0, 1.5);   // around a pole
                List<NVector[]> edges = new ArrayList<>();
                for (int k = 0; k < 4; k++) {
                    int n = rnd.nextInt(k % 2 == 0 ? 3 : 2, 7);
                    NVector[] vs = new NVector[n + (k % 2 == 0 ? 1 : 0)];
                    for (int i = 0; i < n; i++) vs[i] = random(rnd, lon, lat, extent);
                    if (vs.length > n) vs[n] = vs[0];   // a ring
                    for (int i = 0; i + 1 < vs.length; i++) {
                        if (!EllipsoidPredicates.samePosition(vs[i], vs[i + 1])) edges.add(new NVector[]{vs[i], vs[i + 1]});
                    }
                }
                List<Arc> arcs = arrangement(edges);
                if (arcs == null) continue;
                List<NVector> points = new ArrayList<>();
                for (int i = 0; i < 3; i++) points.add(random(rnd, lon, lat, extent));
                points.add(edges.get(0)[0]);
                SnappedArcs out = snap(grid, arcs, points);
                arrangements++;
                anchors += out.anchors;
                for (int[] chain : out.chains) if (chain.length == 1) collapsed++;
                for (int[] chain : out.chains) if (chain.length > 2) moved++;
                SnappedArcs onDoubles = GeographicSnapRounder.snapArcs(arcs, points, Collections.emptyList());
                check(null, arcs, points, onDoubles);
            }
        }
        assertTrue(arrangements > 4 * RUNS);
        assertTrue("collapsed arcs: " + collapsed, collapsed > 0);
        assertTrue("arcs with interior chain sites: " + moved, moved > 0);
        if (Boolean.getBoolean("snapgrid.verbose")) {
            System.out.println(arrangements + " arrangements: " + collapsed + " collapsed arcs, " + moved
                    + " arcs with interior chain sites, " + anchors + " anchors");
        }
    }

    private static NVector random(SplittableRandom rnd, double lon, double lat, double extent) {
        double la = Math.max(-90, Math.min(90, lat + rnd.nextDouble(-extent, extent)));
        return g(lon + rnd.nextDouble(-extent, extent), la);
    }

    /**
     * The arcs of the edges between their crossings, as the overlay selects them; null if two edges touch other
     * than at a common end, overlap, or three edges cross in one point.
     */
    static List<Arc> arrangement(List<NVector[]> edges) {
        int n = edges.size();
        List<List<Object[]>> crossings = new ArrayList<>();   // per edge: {other edge, junction}
        for (int i = 0; i < n; i++) crossings.add(new ArrayList<>());
        for (int i = 0; i < n; i++) {
            NVector[] e = edges.get(i);
            for (int k = i + 1; k < n; k++) {
                NVector[] f = edges.get(k);
                SegmentIntersection kind = EllipsoidPredicates.edgeIntersection(e[0], e[1], f[0], f[1]);
                if (kind == SegmentIntersection.DISJOINT) continue;
                if (kind == SegmentIntersection.TOUCHING) {
                    if (shareEnd(e, f)) continue;
                    return null;
                }
                if (kind == SegmentIntersection.OVERLAPPING) return null;
                Junction j = new Junction(EllipsoidConstructions.crossingVector(e[0], e[1], f[0], f[1]));
                crossings.get(i).add(new Object[]{k, j});
                crossings.get(k).add(new Object[]{i, j});
            }
        }
        List<Arc> arcs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            NVector[] e = edges.get(i);
            List<Object[]> list = crossings.get(i);
            boolean[] tie = {false};
            list.sort((x, y) -> {
                NVector[] f = edges.get((Integer) x[0]), h = edges.get((Integer) y[0]);
                int c = EllipsoidPredicates.compareAlong(e[0], e[1], f[0], f[1], h[0], h[1]);
                if (c == 0 && x != y) tie[0] = true;
                return c;
            });
            if (tie[0]) return null;
            Junction previous = null;
            for (Object[] x : list) {
                arcs.add(new Arc(e[0], e[1], previous, (Junction) x[1]));
                previous = (Junction) x[1];
            }
            arcs.add(new Arc(e[0], e[1], previous, null));
        }
        return arcs;
    }

    private static boolean shareEnd(NVector[] e, NVector[] f) {
        for (NVector p : e) for (NVector q : f) if (EllipsoidPredicates.samePosition(p, q)) return true;
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------
    // the property checks
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Checks the guarantees of snap rounding arcs to a grid, exactly ({@code docs/geographic-fixed-grid.md}, &sect;6):
     * <ul>
     *   <li>every site of the output is a node of the grid (for a fixed grid);</li>
     *   <li>the chain of an arc starts and ends at the owners of its ends, the nearest sites, within &rho;; a vertex
     *   that is a node is its own owner;</li>
     *   <li>every point is represented by its owner, within &rho;;</li>
     *   <li>chain sites lie within &rho; of the edge of their arc, and chords within &kappa;&rho; of its great
     *   ellipse;</li>
     *   <li>chords meet only in common sites, or are the same;</li>
     *   <li>every site keeps its side of the edge of every arc whose chain does not contain it, at its azimuth.</li>
     * </ul>
     *
     * @param grid the fixed grid, or null for the double grid
     */
    static void check(FixedLonLatGrid grid, List<Arc> arcs, List<NVector> points, SnappedArcs out) {
        double sin2Rho = grid == null ? GeographicSnapRounder.SIN2_RHO : grid.sin2Rho();
        double sin2Deviation = grid == null ? GeographicSnapRounder.SIN2_DEVIATION : grid.sin2Deviation();
        List<NVector> sites = out.sites;
        List<NVector[]> chords = new ArrayList<>();
        for (int i = 0; i < arcs.size(); i++) {
            Arc arc = arcs.get(i);
            int[] chain = out.chains[i];
            String at = "arc " + i + " " + arc.a + " - " + arc.d + ": ";
            checkOwner(grid, at + "start ", arc.start, arc.a, chain[0], sites, sin2Rho);
            checkOwner(grid, at + "end ", arc.end, arc.d, chain[chain.length - 1], sites, sin2Rho);
            for (int k = 0; k < chain.length; k++) {
                NVector s = sites.get(chain[k]);
                if (grid != null) assertTrue(at + s, grid.isNode(s));
                assertTrue(at + s, EllipsoidPredicates.compareEdgeDistance(s, arc.a, arc.d, sin2Rho) <= 0);
                if (k + 1 < chain.length) {
                    NVector t = sites.get(chain[k + 1]);
                    assertFalse(at + "chord " + s + " - " + t,
                            SnapPredicates.chordExceeds(arc.a, arc.d, s, t, sin2Deviation));
                    chords.add(new NVector[]{s, t});
                }
            }
        }
        for (int i = 0; i < points.size(); i++) {
            NVector p = points.get(i);
            checkOwner(grid, "point " + p + ": ", null, p, out.pointSites[i], sites, sin2Rho);
        }
        // chords meet only in common sites
        new EdgeContacts(chords).find((a, i, b, j, kind) -> {
            NVector p = chords.get(a)[0], q = chords.get(a)[1], r = chords.get(b)[0], s = chords.get(b)[1];
            String at = p + " - " + q + " and " + r + " - " + s;
            if (kind == SegmentIntersection.CROSSING) fail("crossing chords: " + at);
            if (kind == SegmentIntersection.TOUCHING) {
                assertTrue("chords touch in an interior point: " + at, same(p, r) || same(p, s) || same(q, r) || same(q, s));
            }
            if (kind == SegmentIntersection.OVERLAPPING) {
                assertTrue("partial overlap: " + at, (same(p, r) && same(q, s)) || (same(p, s) && same(q, r)));
            }
            return false;
        });
        // sides
        for (int i = 0; i < arcs.size(); i++) {
            Arc arc = arcs.get(i);
            int[] chain = out.chains[i];
            for (int k = 0; k + 1 < chain.length; k++) {
                NVector b = sites.get(chain[k]), e = sites.get(chain[k + 1]);
                for (NVector q : sites) {
                    if (same(q, b) || same(q, e)) continue;
                    if (EllipsoidPredicates.compareEdgeDistance(q, arc.a, arc.d, sin2Deviation) > 0) continue;
                    if (EllipsoidPredicates.compareAlong(arc.a, arc.d, b, q) >= 0
                            || EllipsoidPredicates.compareAlong(arc.a, arc.d, q, e) >= 0) {
                        continue;
                    }
                    int side = EllipsoidPredicates.orientation(arc.a, arc.d, q);
                    assertNotEquals("a site on an arc is a vertex of its chain: " + q, 0, side);
                    assertEquals("a site changed sides: " + q, side, EllipsoidPredicates.orientation(b, e, q));
                }
            }
        }
    }

    // the site of an end or point is the nearest site, within rho; a vertex that is a node is its own site
    private static void checkOwner(FixedLonLatGrid grid, String at, Junction junction, NVector vertex, int owner,
                                   List<NVector> sites, double sin2Rho) {
        NVector o = sites.get(owner);
        if (junction == null && (grid == null || grid.isNode(vertex))) {
            assertTrue(at + vertex + " is not its own site " + o, same(vertex, o));
            return;
        }
        Summation[] x = junction != null ? junction.x : vertex.exact();
        NVector rounded = junction != null ? EllipsoidConstructions.round(x) : vertex;
        // the rounded vector of a junction is within CROSSING_ERROR of it; the owner is no farther than the
        // candidate, within CROSSING_ERROR plus the checked radius, which leaves that much margin below rho
        assertTrue(at + "owner " + o + " beyond rho", EllipsoidPredicates.compareDistance(rounded, o, sin2Rho) <= 0);
        double[] u = BoxTree.unit(rounded);
        double toOwner = chord(u, BoxTree.unit(o));
        for (NVector s : sites) {
            // a site that is farther by much more than the errors of the unit vectors cannot be nearer
            if (chord(u, BoxTree.unit(s)) > toOwner + 1e-13) continue;
            assertTrue(at + s + " is nearer than the owner " + o, EllipsoidPredicates.compareDistances(x, o, s) <= 0);
        }
    }

    private static double chord(double[] u, double[] v) {
        double dx = u[0] - v[0], dy = u[1] - v[1], dz = u[2] - v[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static boolean same(NVector p, NVector q) {
        return EllipsoidPredicates.samePosition(p, q);
    }
}
