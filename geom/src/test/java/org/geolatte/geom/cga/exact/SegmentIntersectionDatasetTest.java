package org.geolatte.geom.cga.exact;

import org.geolatte.geom.C2D;
import org.geolatte.geom.LineSegment;
import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.SegmentIntersectionResult;
import org.geolatte.geom.cga.exact.CgaDatasets.Rational;
import org.geolatte.geom.cga.exact.CgaDatasets.SegmentCase;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.geolatte.geom.SegmentIntersection.*;
import static org.junit.Assert.*;

/**
 * Tests the exact segment intersection predicates and constructions against the externally generated dataset
 * {@code cga/datasets/v1/segment_intersection2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds two closed segments A-B and C-D (with distinct endpoints), with binary64 coordinates stored as
 * exact bit patterns. The expected answer is the kind of intersection, whether it is proper, and the exact shared
 * points as reduced fractions. The dataset's answers map one-to-one onto {@link SegmentIntersection}:</p>
 * <table>
 *     <caption>Dataset answers and their {@code SegmentIntersection}</caption>
 *     <tr><th>kind</th><th>proper</th><th>points</th><th>{@code SegmentIntersection}</th></tr>
 *     <tr><td>point</td><td>true</td><td>the crossing point, not an endpoint</td><td>{@link SegmentIntersection#CROSSING
 *     CROSSING}</td></tr>
 *     <tr><td>point</td><td>false</td><td>a shared endpoint (touching, T-junction, collinear end to end)</td>
 *     <td>{@link SegmentIntersection#TOUCHING TOUCHING}</td></tr>
 *     <tr><td>overlap</td><td>false</td><td>the two ends of the shared sub-segment</td>
 *     <td>{@link SegmentIntersection#OVERLAPPING OVERLAPPING}</td></tr>
 *     <tr><td>disjoint</td><td>false</td><td>none</td><td>{@link SegmentIntersection#DISJOINT DISJOINT}</td></tr>
 * </table>
 *
 * <p>The ids have the form {@code <family>_<order>}: the 19 families each appear in the 8 combinations of segment
 * order and endpoint direction, e.g. {@code 2143} means the segments B-A and D-C. That gives 152 cases. Below,
 * n = 2<sup>27</sup> and u = (n, n-1).</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Expected</th><th>What it exercises</th></tr>
 *     <tr><td>axes</td><td>crossing at (0, 0)</td><td>segments on the coordinate axes</td></tr>
 *     <tr><td>thirds</td><td>crossing at (1/3, 1/3)</td><td>a crossing point that must be rounded</td></tr>
 *     <tr><td>mixed-fractions</td><td>crossing at (1/3, -1/2)</td><td>a rounded X and an exact Y coordinate</td></tr>
 *     <tr><td>beyond-end</td><td>disjoint</td><td>the lines meet, but beyond the end of a segment</td></tr>
 *     <tr><td>endpoint</td><td>touching at (2, -3)</td><td>the segments share an endpoint</td></tr>
 *     <tr><td>t-junction</td><td>touching at (2, 0)</td><td>an endpoint of one segment in the interior of the
 *     other</td></tr>
 *     <tr><td>parallel</td><td>disjoint</td><td>distinct parallel segments with slope 2</td></tr>
 *     <tr><td>vertical</td><td>disjoint</td><td>distinct vertical segments</td></tr>
 *     <tr><td>collinear-disjoint</td><td>disjoint</td><td>segments on the same line that do not meet</td></tr>
 *     <tr><td>collinear-touch</td><td>touching at (1, 2)</td><td>segments on the same line that meet end to
 *     end</td></tr>
 *     <tr><td>overlap</td><td>overlapping (0, 1)-(2, 5)</td><td>collinear segments that partially overlap</td></tr>
 *     <tr><td>contained</td><td>overlapping (2, 1)-(4, 2)</td><td>one segment inside the other</td></tr>
 *     <tr><td>identical</td><td>overlapping (0, 1)-(2, -3)</td><td>the same segment twice</td></tr>
 *     <tr><td>near-parallel</td><td>crossing at (-n, 1-n)</td><td>directions (n, n-1) and (n+1, n): their cross
 *     product is exactly 1, but the two products round to the same double</td></tr>
 *     <tr><td>near-collinear</td><td>disjoint</td><td>the segment 0-u and the same segment shifted by (1, 1):
 *     parallel, at a cross product of 1, with overlapping projections. A floating point evaluation sees them
 *     touching.</td></tr>
 *     <tr><td>near-touch</td><td>disjoint</td><td>the endpoint (n+1, n) lies just left of the segment 0-2u, at a
 *     cross product of 1. A floating point evaluation reports a touch at that endpoint.</td></tr>
 *     <tr><td>midpoint</td><td>crossing at (2<sup>52</sup>+1/2, 2<sup>52</sup>+1/2)</td><td>the crossing lies
 *     exactly halfway between two adjacent doubles: the tie must round to the even 2<sup>52</sup></td></tr>
 *     <tr><td>subnormal</td><td>crossing at (0, 0)</td><td>endpoints at the smallest subnormal,
 *     2<sup>-1074</sup></td></tr>
 *     <tr><td>wide-span</td><td>crossing at (0, 0)</td><td>endpoints at &plusmn;2<sup>1023</sup>, whose differences
 *     overflow</td></tr>
 * </table>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class SegmentIntersectionDatasetTest {

    private static final List<SegmentCase> CASES = CgaDatasets.segmentCases();

    /**
     * The fixture is complete: 152 distinct cases, of which 80 share a point (56 of them properly), 24 overlap and
     * 48 are disjoint. Every answer agrees with an independent evaluation in exact rational arithmetic on the
     * decoded endpoints (four orientation tests, then the line equations or the overlap of collinear segments).
     * This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(152, CASES.size());
        Map<String, Long> kinds = CASES.stream().collect(Collectors.groupingBy(SegmentCase::kind, TreeMap::new,
                Collectors.counting()));
        assertEquals(Map.of("point", 80L, "overlap", 24L, "disjoint", 48L), kinds);
        assertEquals(56, cases(SegmentCase::proper).size());
        Set<String> ids = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (SegmentCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            Rational[][] p = endpoints(c);
            assertFalse(c.id() + ": A = B", compare(p[0], p[1]) == 0);
            assertFalse(c.id() + ": C = D", compare(p[2], p[3]) == 0);
            assertEquals(c.id(), !c.kind().equals("disjoint"), c.intersects());
            Answer answer = solve(p[0], p[1], p[2], p[3]);
            boolean ok = answer.kind.equals(c.kind()) && answer.proper == c.proper()
                    && answer.points.size() == c.points().size();
            for (int i = 0; ok && i < answer.points.size(); i++) {
                ok = compare(answer.points.get(i), c.points().get(i)) == 0;
            }
            if (!ok) failures.add(c.id());
        }
        assertTrue("Expected answer disagrees with exact arithmetic: " + failures, failures.isEmpty());
    }

    /**
     * The kind of intersection, determined by
     * {@link Predicates#segmentIntersection(double, double, double, double, double, double, double, double)},
     * {@link LineSegment#classifyIntersection(LineSegment)}, {@link LineSegment#intersects(LineSegment)} and
     * {@link Constructions#intersection(LineSegment, LineSegment)}, matches the dataset (see the mapping in the class
     * documentation). The near-parallel, near-collinear and near-touch families defeat a floating point
     * evaluation.
     */
    @Test
    public void classification() {
        List<String> failures = new ArrayList<>();
        Set<SegmentIntersection> seen = new HashSet<>();
        for (SegmentCase c : CASES) {
            double[] p = c.xy();
            SegmentIntersection expected = expectedKind(c);
            seen.add(expected);
            LineSegment<C2D> first = segment(p, 0), second = segment(p, 4);
            SegmentIntersection byPredicate = Predicates.segmentIntersection(p[0], p[1], p[2], p[3], p[4], p[5],
                    p[6], p[7]);
            SegmentIntersection bySegment = first.classifyIntersection(second);
            SegmentIntersection byConstruction = Constructions.intersection(first, second).kind();
            boolean intersects = first.intersects(second);
            if (byPredicate != expected || bySegment != expected || byConstruction != expected
                    || intersects != c.intersects()) {
                failures.add(c.id() + ": expected " + expected + " but predicate gives " + byPredicate
                        + ", classifyIntersection gives " + bySegment + ", construction gives " + byConstruction
                        + " and intersects gives " + intersects);
            }
        }
        assertEquals(Set.of(SegmentIntersection.values()), seen);
        assertNoFailures(failures);
    }

    /**
     * The four orientations that decide the classification, of each endpoint relative to the other segment, are
     * exact: {@link Predicates#orientation(double, double, double, double, double, double)} agrees with exact
     * rational arithmetic, and so does {@link Predicates#crossProductSign} of the two directions. In the near-touch
     * family the orientation of endpoint (n+1, n) is &plusmn;1 although the determinant's two products round to the
     * same double; in the near-collinear and near-parallel families the cross product is &plusmn;1.
     */
    @Test
    public void orientationsAreExact() {
        List<String> failures = new ArrayList<>();
        for (SegmentCase c : CASES) {
            double[] p = c.xy();
            Rational[][] e = endpoints(c);
            expectSign(failures, c, "orientation(A, B, C)", orient(e[0], e[1], e[2]),
                    Predicates.orientation(p[0], p[1], p[2], p[3], p[4], p[5]));
            expectSign(failures, c, "orientation(A, B, D)", orient(e[0], e[1], e[3]),
                    Predicates.orientation(p[0], p[1], p[2], p[3], p[6], p[7]));
            expectSign(failures, c, "orientation(C, D, A)", orient(e[2], e[3], e[0]),
                    Predicates.orientation(p[4], p[5], p[6], p[7], p[0], p[1]));
            expectSign(failures, c, "orientation(C, D, B)", orient(e[2], e[3], e[1]),
                    Predicates.orientation(p[4], p[5], p[6], p[7], p[2], p[3]));
            expectSign(failures, c, "crossProductSign", cross(e[0], e[1], e[2], e[3]),
                    Predicates.crossProductSign(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
        }
        assertNoFailures(failures);
    }

    /**
     * For the crossing segments (proper intersections: families axes, thirds, mixed-fractions, near-parallel,
     * midpoint, subnormal and wide-span), {@link Constructions#crossingPoint(double, double, double, double, double,
     * double, double, double)} and {@link Constructions#intersection(LineSegment, LineSegment)} return the correctly
     * rounded (to nearest, ties to even) coordinates of the exact crossing point, independent of the order and the
     * direction of the segments. The check is independent of the implementation: the exact value must lie within
     * half the gap to the neighbouring double on its side, and in case of a tie the result must be even. In the
     * midpoint family the exact coordinates 2<sup>52</sup> + 1/2 are such a tie, and must round to
     * 2<sup>52</sup>. An exact zero must be returned as positive zero.
     */
    @Test
    public void crossingPointIsCorrectlyRounded() {
        List<String> failures = new ArrayList<>();
        List<SegmentCase> crossing = cases(SegmentCase::proper);
        assertEquals(56, crossing.size());
        for (SegmentCase c : crossing) {
            double[] p = c.xy();
            Rational[] expected = c.points().get(0);
            double[] xy = Constructions.crossingPoint(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            checkRounded(failures, c, "crossingPoint X", xy[0], expected[0]);
            checkRounded(failures, c, "crossingPoint Y", xy[1], expected[1]);
            SegmentIntersectionResult<C2D> result = Constructions.intersection(segment(p, 0), segment(p, 4));
            C2D point = result.point().orElse(null);
            if (point == null || !sameDouble(point.getX(), xy[0]) || !sameDouble(point.getY(), xy[1])) {
                failures.add(c.id() + ": intersection() gives " + point + ", crossingPoint gives ("
                        + xy[0] + ", " + xy[1] + ")");
            }
            if (c.family().equals("midpoint") && (xy[0] != 0x1p52 || xy[1] != 0x1p52)) {
                failures.add(c.id() + ": the tie must round to 2^52, but got (" + xy[0] + ", " + xy[1] + ")");
            }
        }
        assertNoFailures(failures);
    }

    /**
     * {@link Predicates#orientationOfCrossing} decides exactly where the (generally unrepresentable) intersection X
     * of the lines through the segments lies, for every case with a single shared point on non-parallel lines
     * (all point cases except collinear-touch):
     * <ul>
     *     <li>on each of the two lines themselves (orientation 0);</li>
     *     <li>relative to horizontal reference lines y = r and vertical reference lines x = r, for r a double near
     *     the expected coordinate and its two neighbours: the orientation must equal the exact sign of the expected
     *     coordinate minus r (negated for the vertical line, which points upwards). The neighbours make sure that
     *     the predicate distinguishes the exact point from every nearby double.</li>
     * </ul>
     */
    @Test
    public void orientationOfCrossingIsExact() {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (SegmentCase c : CASES) {
            Rational[][] e = endpoints(c);
            if (!c.kind().equals("point") || cross(e[0], e[1], e[2], e[3]) == 0) continue;
            checked++;
            double[] p = c.xy();
            Rational x = c.points().get(0)[0], y = c.points().get(0)[1];
            expectCrossingOrientation(failures, c, "line A-B", 0, p[0], p[1], p[2], p[3]);
            expectCrossingOrientation(failures, c, "line C-D", 0, p[4], p[5], p[6], p[7]);
            for (double r : neighbourhood(y)) {
                expectCrossingOrientation(failures, c, "y = " + r, y.compareTo(r), 0, r, 1, r);
            }
            for (double r : neighbourhood(x)) {
                expectCrossingOrientation(failures, c, "x = " + r, -x.compareTo(r), r, 0, r, 1);
            }
        }
        assertEquals(72, checked);
        assertNoFailures(failures);
    }

    /**
     * For touching segments (families endpoint, t-junction and collinear-touch), the shared point is an endpoint,
     * and {@link Constructions#intersection(LineSegment, LineSegment)} returns it exactly.
     */
    @Test
    public void touchingPointIsExact() {
        List<String> failures = new ArrayList<>();
        List<SegmentCase> touching = cases(c -> c.kind().equals("point") && !c.proper());
        assertEquals(24, touching.size());
        for (SegmentCase c : touching) {
            double[] p = c.xy();
            SegmentIntersectionResult<C2D> result = Constructions.intersection(segment(p, 0), segment(p, 4));
            C2D point = result.point().orElse(null);
            if (result.kind() != TOUCHING || point == null || !equal(point, c.points().get(0))) {
                failures.add(c.id() + ": expected touching at " + format(c.points().get(0)) + " but got " + result);
            }
        }
        assertNoFailures(failures);
    }

    /**
     * For overlapping segments (families overlap, contained and identical), the ends of the shared sub-segment are
     * endpoints of the input, and {@link Constructions#intersection(LineSegment, LineSegment)} returns them
     * exactly. The dataset lists them in increasing order of x, then y; the order of the result is not specified,
     * so it is not checked.
     */
    @Test
    public void overlapIsExact() {
        List<String> failures = new ArrayList<>();
        List<SegmentCase> overlapping = cases(c -> c.kind().equals("overlap"));
        assertEquals(24, overlapping.size());
        for (SegmentCase c : overlapping) {
            double[] p = c.xy();
            SegmentIntersectionResult<C2D> result = Constructions.intersection(segment(p, 0), segment(p, 4));
            LineSegment<C2D> overlap = result.overlap().orElse(null);
            Rational[] first = c.points().get(0), last = c.points().get(1);
            boolean ok = result.kind() == OVERLAPPING && overlap != null
                    && ((equal(overlap.getStartPosition(), first) && equal(overlap.getEndPosition(), last))
                    || (equal(overlap.getStartPosition(), last) && equal(overlap.getEndPosition(), first)));
            if (!ok) {
                failures.add(c.id() + ": expected overlap " + format(first) + "-" + format(last) + " but got "
                        + result);
            }
        }
        assertNoFailures(failures);
    }

    /**
     * {@link Constructions#crossingPoint(double, double, double, double, double, double, double, double)} only
     * constructs proper crossings: for all other cases (touching, overlapping and disjoint, including the
     * near-collinear and near-touch traps) it throws an {@link IllegalArgumentException}.
     */
    @Test
    public void crossingPointRejectsNonCrossing() {
        List<String> failures = new ArrayList<>();
        List<SegmentCase> notCrossing = cases(c -> !c.proper());
        assertEquals(96, notCrossing.size());
        for (SegmentCase c : notCrossing) {
            double[] p = c.xy();
            try {
                double[] xy = Constructions.crossingPoint(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
                failures.add(c.id() + ": expected an exception but got (" + xy[0] + ", " + xy[1] + ")");
            } catch (IllegalArgumentException expected) {
                // the segments do not cross
            }
        }
        assertNoFailures(failures);
    }

    // ---------------------------------------------------------------------------------------------------------

    private static List<SegmentCase> cases(Predicate<SegmentCase> filter) {
        return CASES.stream().filter(filter).collect(Collectors.toList());
    }

    private static void assertNoFailures(List<String> failures) {
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static SegmentIntersection expectedKind(SegmentCase c) {
        switch (c.kind()) {
            case "point":
                return c.proper() ? CROSSING : TOUCHING;
            case "overlap":
                return OVERLAPPING;
            case "disjoint":
                return DISJOINT;
            default:
                throw new IllegalStateException("Unknown kind " + c.kind());
        }
    }

    private static LineSegment<C2D> segment(double[] p, int offset) {
        return new LineSegment<>(new C2D(p[offset], p[offset + 1]), new C2D(p[offset + 2], p[offset + 3]));
    }

    // the exact endpoints A, B, C, D as {x, y} pairs
    private static Rational[][] endpoints(SegmentCase c) {
        double[] p = c.xy();
        Rational[][] e = new Rational[4][];
        for (int i = 0; i < 4; i++) e[i] = new Rational[]{Rational.of(p[2 * i]), Rational.of(p[2 * i + 1])};
        return e;
    }

    // the exact sign of (b - a) x (c - a)
    private static int orient(Rational[] a, Rational[] b, Rational[] c) {
        return b[0].subtract(a[0]).multiply(c[1].subtract(a[1]))
                .subtract(b[1].subtract(a[1]).multiply(c[0].subtract(a[0]))).signum();
    }

    // the exact sign of (b - a) x (d - c)
    private static int cross(Rational[] a, Rational[] b, Rational[] c, Rational[] d) {
        return b[0].subtract(a[0]).multiply(d[1].subtract(c[1]))
                .subtract(b[1].subtract(a[1]).multiply(d[0].subtract(c[0]))).signum();
    }

    // lexicographic order on (x, y)
    private static int compare(Rational[] p, Rational[] q) {
        int cx = p[0].compareTo(q[0]);
        return cx != 0 ? cx : p[1].compareTo(q[1]);
    }

    private static Rational[] lexMin(Rational[] p, Rational[] q) {
        return compare(p, q) <= 0 ? p : q;
    }

    private static Rational[] lexMax(Rational[] p, Rational[] q) {
        return compare(p, q) >= 0 ? p : q;
    }

    private record Answer(String kind, boolean proper, List<Rational[]> points) {
    }

    // independent oracle in exact rational arithmetic, following the dataset's conventions
    private static Answer solve(Rational[] a, Rational[] b, Rational[] c, Rational[] d) {
        int o1 = orient(a, b, c), o2 = orient(a, b, d), o3 = orient(c, d, a), o4 = orient(c, d, b);
        if (o1 == 0 && o2 == 0 && o3 == 0 && o4 == 0) {
            // collinear: on a line, lexicographic order is the order along the line
            Rational[] lo = lexMax(lexMin(a, b), lexMin(c, d));
            Rational[] hi = lexMin(lexMax(a, b), lexMax(c, d));
            int cmp = compare(lo, hi);
            if (cmp > 0) return new Answer("disjoint", false, List.of());
            if (cmp == 0) return new Answer("point", false, Collections.singletonList(lo));
            return new Answer("overlap", false, List.of(lo, hi));
        }
        if (o1 * o2 > 0 || o3 * o4 > 0) return new Answer("disjoint", false, List.of());
        // X = a + t (b - a), with t = orient(c, d, a) / (orient(c, d, a) - orient(c, d, b))
        Rational alpha = orientValue(c, d, a), beta = orientValue(c, d, b);
        Rational t = alpha.divide(alpha.subtract(beta));
        Rational[] x = {a[0].add(t.multiply(b[0].subtract(a[0]))), a[1].add(t.multiply(b[1].subtract(a[1])))};
        boolean atEndpoint = compare(x, a) == 0 || compare(x, b) == 0 || compare(x, c) == 0 || compare(x, d) == 0;
        return new Answer("point", !atEndpoint, Collections.singletonList(x));
    }

    private static Rational orientValue(Rational[] a, Rational[] b, Rational[] c) {
        return b[0].subtract(a[0]).multiply(c[1].subtract(a[1]))
                .subtract(b[1].subtract(a[1]).multiply(c[0].subtract(a[0])));
    }

    private static void expectSign(List<String> failures, SegmentCase c, String what, int expected, int actual) {
        if (expected != actual) failures.add(c.id() + ": " + what + " is " + actual + ", expected " + expected);
    }

    private static void expectCrossingOrientation(List<String> failures, SegmentCase c, String reference,
                                                  int expected, double ax, double ay, double bx, double by) {
        double[] p = c.xy();
        try {
            int actual = Predicates.orientationOfCrossing(ax, ay, bx, by,
                    p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            if (actual != expected) {
                failures.add(c.id() + ": orientation relative to " + reference + " is " + actual
                        + ", expected " + expected);
            }
        } catch (RuntimeException e) {
            failures.add(c.id() + ": orientation relative to " + reference + " throws " + e);
        }
    }

    // a double near v, and its two neighbours
    private static double[] neighbourhood(Rational v) {
        double r = v.approximate();
        return new double[]{Math.nextDown(r), r, Math.nextUp(r)};
    }

    private static boolean equal(C2D position, Rational[] expected) {
        return expected[0].compareTo(position.getX()) == 0 && expected[1].compareTo(position.getY()) == 0;
    }

    private static String format(Rational[] point) {
        return "(" + point[0] + ", " + point[1] + ")";
    }

    private static boolean sameDouble(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    // independent check that r is the correctly rounded (to nearest, ties to even) value of exact
    private static void checkRounded(List<String> failures, SegmentCase c, String what, double r, Rational exact) {
        String prefix = c.id() + ": " + what + " = " + r + " for exact " + exact;
        if (!Double.isFinite(r)) {
            failures.add(prefix + " is not finite");
            return;
        }
        if (Double.doubleToRawLongBits(r) == Double.doubleToRawLongBits(-0.0)) {
            failures.add(prefix + " is negative zero");
            return;
        }
        Rational diff = exact.subtract(Rational.of(r));
        int side = diff.signum();
        if (side == 0) return;
        double gap = side > 0 ? Math.nextUp(r) - r : r - Math.nextDown(r);
        Rational halfGap = Rational.of(gap).divide(Rational.of(2));
        Rational distance = side > 0 ? diff : Rational.ZERO.subtract(diff);
        int cmp = distance.compareTo(halfGap);
        if (cmp > 0) {
            failures.add(prefix + " is not the nearest double");
        } else if (cmp == 0 && (Double.doubleToRawLongBits(r) & 1) != 0) {
            failures.add(prefix + " is a tie that is not rounded to even");
        }
    }
}
