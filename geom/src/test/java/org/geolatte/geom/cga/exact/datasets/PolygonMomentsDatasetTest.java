package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Area;
import org.geolatte.geom.cga.Centroid;
import org.geolatte.geom.cga.exact.PolygonMoments;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.MomentsCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.MomentsRing;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_2D_METER;
import static org.junit.Assert.*;

/**
 * Tests {@link PolygonMoments}, {@link Area} and {@link Centroid} against the externally generated dataset
 * {@code cga/datasets/v1/polygon_moments2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds a set of rings, each a shell or a hole, with binary64 coordinates stored as exact bit patterns.
 * A ring is closed implicitly; its last position may repeat the first. The expected answers are exact fractions:</p>
 * <ul>
 *     <li>the area {@code sum |A(shell)| - sum |A(hole)|}, with A the signed shoelace area of a ring. A shell counts
 *     positively and a hole negatively whatever the orientation of the ring, so the area is negative if the holes
 *     enclose more area than the shells. A ring with a signed area of exactly zero contributes nothing, not even its
 *     first moments;</li>
 *     <li>the sign of the area;</li>
 *     <li>the centroid of that weighted area, absent if the area is zero.</li>
 * </ul>
 * <p>These are the conventions of {@link PolygonMoments}, and through it of {@link Area} and {@link Centroid}, which
 * promise correctly rounded results (to nearest, ties to even). The tests check them with
 * {@link CgaDatasets#roundingError}, independently of the implementation.</p>
 *
 * <p>The answers were built by construction: small integer seeds whose area and centroid follow from decomposing them
 * into rectangles and triangles, scaled exactly by 2<sup>k</sup> (area times 2<sup>2k</sup>, centroid times
 * 2<sup>k</sup>) or translated by integers. The ids have the form {@code <family>_e<k>_v<r><s><c>}: every seed and
 * scale appears in eight variants that may not change the answer. Bit {@code r} reverses every ring and the order of
 * the rings, {@code s} starts every ring at its second position, and {@code c} repeats the first position at the end.
 * That gives 184 cases. Below, n = 2<sup>27</sup>.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Area, centroid (unscaled)</th><th>What it exercises</th></tr>
 *     <tr><td>square</td><td>0, -1074</td><td>1, (1/2, 1/2)</td><td>the unit square; at 2<sup>-1074</sup> the area
 *     is far below the smallest subnormal and rounds to zero, while its sign is still positive</td></tr>
 *     <tr><td>triangle</td><td>-1074, -1022, -1, 0, 512, 513</td><td>1/2, (1/3, 1/3)</td><td>the unit right
 *     triangle from subnormal coordinates up to an area of exactly 2<sup>1023</sup> (k = 512) and an area of
 *     2<sup>1025</sup>, which overflows to infinity (k = 513)</td></tr>
 *     <tr><td>l-shape</td><td>0</td><td>4, (3/4, 5/4)</td><td>a non-convex ring</td></tr>
 *     <tr><td>l-shape-translated, l-shape-mixed</td><td>0</td><td>4, centroid translated</td><td>the L-shape
 *     translated to (2<sup>52</sup>, 2<sup>52</sup>) and (-2<sup>52</sup>, 2<sup>40</sup>), where coordinates have
 *     no fractional bits; the computation relative to the first position must remove the cancellation</td></tr>
 *     <tr><td>square-with-hole</td><td>-1, 0</td><td>14, (29/14, 2)</td><td>a shell with a hole</td></tr>
 *     <tr><td>two-shells</td><td>0</td><td>3/2, (10/9, 4/9)</td><td>two disjoint shells</td></tr>
 *     <tr><td>negative</td><td>0</td><td>-3, (7/6, 7/6)</td><td>a hole larger than its shell</td></tr>
 *     <tr><td>zero-area-rings</td><td>0</td><td>1, (1/2, 1/2)</td><td>the unit square with a collinear shell and a
 *     bow-tie hole (two lobes of opposite orientation), which have zero signed area and do not change the
 *     result</td></tr>
 *     <tr><td>collinear</td><td>0</td><td>0, none</td><td>only a collinear ring</td></tr>
 *     <tr><td>cancelled</td><td>0</td><td>0, none</td><td>a hole that cancels its shell exactly</td></tr>
 *     <tr><td>sliver</td><td>-500, 0, 500</td><td>1/2, ((2n+1)/3, (2n-1)/3)</td><td>the triangle (0, 0),
 *     (n, n-1), (n+1, n): twice its area is exactly 1, but the products in the shoelace formula are about
 *     2<sup>54</sup></td></tr>
 *     <tr><td>centroid-tie</td><td>0</td><td>1, (2<sup>52</sup>+1/2, 2<sup>52</sup>+3/2)</td><td>the unit square at
 *     (2<sup>52</sup>, 2<sup>52</sup>+1): both centroid coordinates lie halfway between adjacent doubles, and must
 *     round to the even one</td></tr>
 *     <tr><td>area-tie</td><td>0</td><td>(n+1)(n/2+1), the centre</td><td>a rectangle whose odd integer area lies
 *     in [2<sup>53</sup>, 2<sup>54</sup>), halfway between adjacent doubles</td></tr>
 * </table>
 *
 * <p>For {@link Area} and {@link Centroid}, the rings are assembled into polygons: each shell becomes a polygon, and
 * the holes are added to the polygon of the first shell. Both classes sum over all shells and holes of all polygons,
 * so this does not change the answer. A geometry collection that adds a point and a line string, which have no area,
 * must give the same results. For a zero area {@link Centroid} falls back to the centroid of the rings as lines,
 * which the dataset does not cover.</p>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class PolygonMomentsDatasetTest {

    private static final List<MomentsCase> CASES = CgaDatasets.momentsCases();

    /**
     * The fixture is complete: 184 distinct cases, with 160 positive, 8 negative and 16 zero areas. Every answer
     * agrees with an independent evaluation of the shoelace formula in exact rational arithmetic on the decoded
     * coordinates. This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(184, CASES.size());
        Map<Integer, Long> signs = CASES.stream().collect(Collectors.groupingBy(MomentsCase::areaSign, TreeMap::new,
                Collectors.counting()));
        assertEquals(Map.of(1, 160L, -1, 8L, 0, 16L), signs);
        Set<String> ids = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (MomentsCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            Rational[] m = exactMoments(c);   // 2A, Mx, My
            Rational area = m[0].divide(Rational.of(2));
            boolean ok = area.equals(c.area()) && area.signum() == c.areaSign();
            if (m[0].signum() == 0) {
                ok &= c.cx() == null && c.cy() == null;
            } else {
                Rational den = m[0].multiply(Rational.of(3));
                ok &= m[1].divide(den).equals(c.cx()) && m[2].divide(den).equals(c.cy());
            }
            if (!ok) failures.add(c.id());
        }
        assertTrue("Expected answer disagrees with exact arithmetic: " + failures, failures.isEmpty());
    }

    /**
     * {@link PolygonMoments#areaSignum()} is the exact sign of the area, with and without the centroid. It is
     * positive in the subnormal cases, where the area itself rounds to zero.
     */
    @Test
    public void areaSignum() {
        check(c -> {
            int withCentroid = moments(c, true).areaSignum(), without = moments(c, false).areaSignum();
            if (withCentroid != c.areaSign() || without != c.areaSign()) {
                return "area sign is " + withCentroid + " (with centroid) and " + without + " (without), expected "
                        + c.areaSign();
            }
            return null;
        });
    }

    /**
     * {@link PolygonMoments#area()} is the correctly rounded area, with and without the centroid: underflow to zero,
     * overflow to infinity and the ties of the area-tie family included.
     */
    @Test
    public void areaIsCorrectlyRounded() {
        check(c -> roundedError("area (with centroid)", moments(c, true).area(), c.area()));
        check(c -> roundedError("area (without centroid)", moments(c, false).area(), c.area()));
    }

    /**
     * {@link PolygonMoments#centroid()} returns the correctly rounded centroid for a non-zero area, including the
     * ties of the centroid-tie family, and throws an {@link IllegalArgumentException} for a zero area.
     */
    @Test
    public void centroidIsCorrectlyRounded() {
        check(c -> {
            PolygonMoments moments = moments(c, true);
            if (c.areaSign() == 0) {
                try {
                    double[] xy = moments.centroid();
                    return "expected an exception for a zero area, but got (" + xy[0] + ", " + xy[1] + ")";
                } catch (IllegalArgumentException expected) {
                    return null;
                }
            }
            return centroidError("centroid", moments.centroid(), c);
        });
    }

    /**
     * The eight variants of each seed and scale (reversed rings and ring order, another start position, explicit
     * closure) give bitwise identical areas and centroids: the results do not depend on the order of the rings or
     * of their positions, nor on the orientation of the rings.
     */
    @Test
    public void variantsGiveIdenticalResults() {
        Map<String, List<MomentsCase>> groups = CASES.stream().collect(Collectors.groupingBy(
                c -> c.id().substring(0, c.id().lastIndexOf("_v")), LinkedHashMap::new, Collectors.toList()));
        assertEquals(23, groups.size());
        List<String> failures = new ArrayList<>();
        for (List<MomentsCase> group : groups.values()) {
            assertEquals(8, group.size());
            Set<String> results = new HashSet<>();
            for (MomentsCase c : group) {
                PolygonMoments m = moments(c, true);
                double[] xy = m.areaSignum() == 0 ? new double[0] : m.centroid();
                List<Long> bits = new ArrayList<>();
                bits.add(Double.doubleToRawLongBits(m.area()));
                for (double v : xy) bits.add(Double.doubleToRawLongBits(v));
                results.add(bits.toString());
            }
            if (results.size() != 1) failures.add(group.get(0).id() + " and its variants differ: " + results);
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /**
     * {@link Area#of(Geometry)} is the correctly rounded area of the rings assembled into a polygon or
     * multipolygon, and of a geometry collection that also holds a point and a line string.
     */
    @Test
    public void areaOfGeometry() {
        check(c -> roundedError("Area.of(polygonal)", Area.of(polygonal(c)), c.area()));
        check(c -> roundedError("Area.of(collection)", Area.of(collection(c)), c.area()));
    }

    /**
     * {@link Centroid#of2D(Geometry)} and {@link Centroid#of(Geometry)} give the correctly rounded centroid of the
     * rings assembled into a polygon or multipolygon, and of a geometry collection that also holds a point and a line
     * string (which do not count when the area is non-zero). Only cases with a non-zero area are checked.
     */
    @Test
    public void centroidOfGeometry() {
        check(c -> c.areaSign() == 0 ? null : centroidError("Centroid.of2D(polygonal)",
                Centroid.of2D(polygonal(c)), c));
        check(c -> c.areaSign() == 0 ? null : centroidError("Centroid.of2D(collection)",
                Centroid.of2D(collection(c)), c));
        check(c -> {
            if (c.areaSign() == 0) return null;
            Point<C2D> point = Centroid.of(polygonal(c));
            return centroidError("Centroid.of(polygonal)", new double[]{point.getPosition().getX(),
                    point.getPosition().getY()}, c);
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void check(Function<MomentsCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (MomentsCase c : CASES) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c.id() + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static String roundedError(String what, double r, Rational exact) {
        String error = CgaDatasets.roundingError(r, exact);
        return error == null ? null : what + " = " + r + " for exact " + exact + " " + error;
    }

    private static String centroidError(String what, double[] xy, MomentsCase c) {
        if (xy == null || xy.length != 2) return what + " is missing";
        String x = roundedError(what + " X", xy[0], c.cx());
        String y = roundedError(what + " Y", xy[1], c.cy());
        return x == null ? y : y == null ? x : x + "; " + y;
    }

    private static PolygonMoments moments(MomentsCase c, boolean withCentroid) {
        PolygonMoments moments = new PolygonMoments(withCentroid);
        for (MomentsRing ring : c.rings()) moments.addRing(ring.xs(), ring.ys(), ring.size(), ring.hole());
        return moments;
    }

    // the rings as polygons: one per shell, with all holes in the polygon of the first shell
    private static List<Polygon<C2D>> polygons(MomentsCase c) {
        List<LinearRing<C2D>> shells = new ArrayList<>(), holes = new ArrayList<>();
        for (MomentsRing ring : c.rings()) (ring.hole() ? holes : shells).add(linearRing(ring));
        assertFalse(c.id() + " has no shell", shells.isEmpty());
        List<Polygon<C2D>> polygons = new ArrayList<>();
        for (int i = 0; i < shells.size(); i++) {
            List<LinearRing<C2D>> rings = new ArrayList<>();
            rings.add(shells.get(i));
            if (i == 0) rings.addAll(holes);
            polygons.add(polygon(rings));
        }
        return polygons;
    }

    @SuppressWarnings("unchecked")
    private static Polygon<C2D> polygon(List<LinearRing<C2D>> rings) {
        return new Polygon<>(rings.toArray(new LinearRing[0]));
    }

    @SuppressWarnings("unchecked")
    private static Geometry<C2D> polygonal(MomentsCase c) {
        List<Polygon<C2D>> polygons = polygons(c);
        return polygons.size() == 1 ? polygons.get(0) : new MultiPolygon<>(polygons.toArray(new Polygon[0]));
    }

    @SuppressWarnings("unchecked")
    private static Geometry<C2D> collection(MomentsCase c) {
        List<Geometry<C2D>> members = new ArrayList<>(polygons(c));
        members.add(new Point<>(new C2D(-7, 11), PROJECTED_2D_METER));
        members.add(new LineString<>(PositionSequenceBuilders.variableSized(C2D.class)
                .add(-5, -5).add(13, 2).toPositionSequence(), PROJECTED_2D_METER));
        return new GeometryCollection<>(members.toArray(new Geometry[0]));
    }

    // a linear ring must be closed explicitly
    private static LinearRing<C2D> linearRing(MomentsRing ring) {
        PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.variableSized(C2D.class);
        for (int i = 0; i < ring.size(); i++) builder.add(ring.xs()[i], ring.ys()[i]);
        if (!ring.isClosed()) builder.add(ring.xs()[0], ring.ys()[0]);
        return new LinearRing<>(builder.toPositionSequence(), PROJECTED_2D_METER);
    }

    // the exact doubled area 2A and first moments Mx, My, with the conventions of the dataset
    private static Rational[] exactMoments(MomentsCase c) {
        Rational[] total = {Rational.ZERO, Rational.ZERO, Rational.ZERO};
        for (MomentsRing ring : c.rings()) {
            Rational[] terms = {Rational.ZERO, Rational.ZERO, Rational.ZERO};
            int n = ring.size();
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                Rational x = Rational.of(ring.xs()[i]), y = Rational.of(ring.ys()[i]);
                Rational u = Rational.of(ring.xs()[j]), v = Rational.of(ring.ys()[j]);
                Rational cross = x.multiply(v).subtract(u.multiply(y));
                terms[0] = terms[0].add(cross);
                terms[1] = terms[1].add(x.add(u).multiply(cross));
                terms[2] = terms[2].add(y.add(v).multiply(cross));
            }
            int factor = (ring.hole() ? -1 : 1) * terms[0].signum();
            for (int k = 0; k < 3; k++) {
                total[k] = factor > 0 ? total[k].add(terms[k]) : factor < 0 ? total[k].subtract(terms[k]) : total[k];
            }
        }
        return total;
    }
}
