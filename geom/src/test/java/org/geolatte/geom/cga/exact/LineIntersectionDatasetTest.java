package org.geolatte.geom.cga.exact;

import org.geolatte.geom.C2D;
import org.geolatte.geom.LineSegment;
import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.SegmentIntersectionResult;
import org.geolatte.geom.cga.exact.CgaDatasets.LineCase;
import org.geolatte.geom.cga.exact.CgaDatasets.Rational;
import org.junit.Test;

import java.util.ArrayList;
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
 * Tests the exact line and segment intersection predicates and constructions against the externally generated
 * dataset {@code cga/datasets/v1/line_intersection2d.jsonl} (see {@link CgaDatasets} and the README next to the
 * file).
 *
 * <p>Each case holds two <em>infinite</em> lines, the first through A and B, the second through C and D (always
 * distinct points), with binary64 coordinates stored as exact bit patterns. The expected answer is the kind of
 * intersection ({@code unique}, {@code parallel} or {@code coincident}) and, for a unique intersection, its exact
 * coordinates as reduced fractions. The intersection may lie beyond the endpoints.</p>
 *
 * <p>geolatte-geom has no construction for the intersection of infinite lines, so the dataset is used as
 * follows:</p>
 * <ul>
 *     <li>the kind is checked with {@link Predicates#crossProductSign} (zero for parallel directions) and
 *     {@link Predicates#orientation} (coincident lines);</li>
 *     <li>the exact intersection point is checked with {@link Predicates#orientationOfCrossing}, which decides
 *     exactly on which side of a reference line the intersection point of two lines lies;</li>
 *     <li>reading the lines as segments A-B and C-D, the expected {@link SegmentIntersection} is derived exactly
 *     from the dataset point. Segments that cross are checked with
 *     {@link Constructions#crossingPoint(double, double, double, double, double, double, double, double)}, which
 *     promises correctly rounded coordinates.</li>
 * </ul>
 *
 * <p>The ids have the form {@code <family>_<order>}: the 14 families each appear in the 8 combinations of line
 * order and endpoint direction, e.g. {@code 2143} means the lines B-A and D-C. That gives 112 cases.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Kind</th><th>As segments</th><th>What it exercises</th></tr>
 *     <tr><td>axes</td><td>unique (0, 0)</td><td>crossing</td><td>the coordinate axes</td></tr>
 *     <tr><td>thirds</td><td>unique (1/3, 1/3)</td><td>crossing</td><td>a crossing point that must be rounded</td></tr>
 *     <tr><td>mixed-fractions</td><td>unique (1/3, -1/2)</td><td>crossing</td><td>a rounded X and an exact
 *     Y coordinate</td></tr>
 *     <tr><td>outside</td><td>unique (3, 3)</td><td>disjoint</td><td>the lines meet beyond the endpoints</td></tr>
 *     <tr><td>endpoint</td><td>unique (2, -3)</td><td>touching</td><td>the lines meet at a shared endpoint</td></tr>
 *     <tr><td>parallel</td><td>parallel</td><td>disjoint</td><td>distinct parallel lines with slope 2</td></tr>
 *     <tr><td>vertical</td><td>parallel</td><td>disjoint</td><td>distinct vertical lines</td></tr>
 *     <tr><td>coincident</td><td>coincident</td><td>disjoint</td><td>the same line through four distinct points;
 *     the segments do not overlap</td></tr>
 *     <tr><td>identical</td><td>coincident</td><td>overlapping</td><td>the same segment twice</td></tr>
 *     <tr><td>near-parallel</td><td>unique (-n, 1-n)</td><td>disjoint</td><td>directions (n, n-1) and (n+1, n),
 *     n = 2<sup>27</sup>: their cross product is exactly 1, but the two products round to the same double</td></tr>
 *     <tr><td>near-coincident</td><td>parallel</td><td>disjoint</td><td>distinct parallel lines so close that
 *     a floating point evaluation finds them coincident</td></tr>
 *     <tr><td>midpoint</td><td>unique (2<sup>52</sup>+1/2, 2<sup>52</sup>+1/2)</td><td>crossing</td><td>the
 *     crossing lies exactly halfway between two adjacent doubles: the tie must round to the even
 *     2<sup>52</sup></td></tr>
 *     <tr><td>subnormal</td><td>unique (0, 0)</td><td>crossing</td><td>endpoints at the smallest subnormal,
 *     2<sup>-1074</sup></td></tr>
 *     <tr><td>wide-span</td><td>unique (0, 0)</td><td>crossing</td><td>endpoints at &plusmn;2<sup>1023</sup>,
 *     whose differences overflow</td></tr>
 * </table>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class LineIntersectionDatasetTest {

    private static final List<LineCase> CASES = CgaDatasets.lineCases();

    /**
     * The fixture is complete: 112 distinct cases with 72 unique, 24 parallel and 16 coincident intersections. Every
     * answer agrees with independent exact rational arithmetic on the decoded endpoints: the directions of unique
     * lines are not parallel and the expected point lies on both lines; the directions of the other cases are
     * parallel, and C lies on line A-B exactly for coincident lines. This guards against a corrupted copy of the
     * resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(112, CASES.size());
        Set<String> ids = new HashSet<>();
        Map<String, Long> kinds = CASES.stream().collect(Collectors.groupingBy(LineCase::kind, TreeMap::new,
                Collectors.counting()));
        assertEquals(Map.of("unique", 72L, "parallel", 24L, "coincident", 16L), kinds);
        List<String> failures = new ArrayList<>();
        for (LineCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            Rational[] p = exact(c.xy());
            assertFalse(c.id() + ": A = B", p[0].equals(p[2]) && p[1].equals(p[3]));
            assertFalse(c.id() + ": C = D", p[4].equals(p[6]) && p[5].equals(p[7]));
            assertEquals(c.id(), !c.kind().equals("parallel"), c.intersects());
            int cross = cross(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            boolean ok;
            if (c.isUnique()) {
                ok = cross != 0
                        && cross(p[0], p[1], p[2], p[3], p[0], p[1], c.x(), c.y()) == 0
                        && cross(p[4], p[5], p[6], p[7], p[4], p[5], c.x(), c.y()) == 0;
            } else {
                boolean onFirstLine = cross(p[0], p[1], p[2], p[3], p[0], p[1], p[4], p[5]) == 0;
                ok = c.x() == null && cross == 0 && onFirstLine == c.kind().equals("coincident");
            }
            if (!ok) failures.add(c.id());
        }
        assertTrue("Expected answer disagrees with exact arithmetic: " + failures, failures.isEmpty());
    }

    /**
     * The directions of the lines are parallel ({@link Predicates#crossProductSign} is 0) exactly when the
     * intersection is not unique; parallel lines are coincident exactly when C and D lie on line A-B
     * ({@link Predicates#orientation} is 0). The near-parallel and near-coincident families defeat a floating point
     * evaluation of these predicates.
     */
    @Test
    public void parallelismByCrossProduct() {
        List<String> failures = new ArrayList<>();
        for (LineCase c : CASES) {
            double[] p = c.xy();
            int cross = Predicates.crossProductSign(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            if ((cross != 0) != c.isUnique()) {
                failures.add(c.id() + ": cross product sign " + cross + " for kind " + c.kind());
                continue;
            }
            if (!c.isUnique()) {
                boolean coincident = Predicates.orientation(p[0], p[1], p[2], p[3], p[4], p[5]) == 0
                        && Predicates.orientation(p[0], p[1], p[2], p[3], p[6], p[7]) == 0;
                if (coincident != c.kind().equals("coincident")) {
                    failures.add(c.id() + ": coincident = " + coincident + " for kind " + c.kind());
                }
            }
        }
        assertNoFailures(failures);
    }

    /**
     * {@link Predicates#orientationOfCrossing} decides exactly where the (generally unrepresentable) intersection X
     * of the two lines lies:
     * <ul>
     *     <li>on each of the two lines themselves (orientation 0);</li>
     *     <li>relative to horizontal reference lines y = r and vertical reference lines x = r, for r a double near
     *     the expected coordinate and its two neighbours: the orientation must equal the exact sign of the expected
     *     coordinate minus r (negated for the vertical line, which points upwards). The neighbours make sure that
     *     the predicate distinguishes the exact point from every nearby double.</li>
     * </ul>
     * <p>For parallel and coincident lines, the predicate must throw an {@link IllegalArgumentException}.</p>
     */
    @Test
    public void orientationOfCrossingIsExact() {
        List<String> failures = new ArrayList<>();
        for (LineCase c : CASES) {
            double[] p = c.xy();
            if (!c.isUnique()) {
                try {
                    Predicates.orientationOfCrossing(0, 0, 1, 0, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
                    failures.add(c.id() + ": no exception for " + c.kind() + " lines");
                } catch (IllegalArgumentException expected) {
                    // the lines have no unique intersection
                }
                continue;
            }
            expectCrossingOrientation(failures, c, "line A-B", 0, p[0], p[1], p[2], p[3]);
            expectCrossingOrientation(failures, c, "line C-D", 0, p[4], p[5], p[6], p[7]);
            for (double r : neighbourhood(c.y())) {
                expectCrossingOrientation(failures, c, "y = " + r, c.y().compareTo(r), 0, r, 1, r);
            }
            for (double r : neighbourhood(c.x())) {
                expectCrossingOrientation(failures, c, "x = " + r, -c.x().compareTo(r), r, 0, r, 1);
            }
        }
        assertNoFailures(failures);
    }

    /**
     * Read as segments A-B and C-D, the expected {@link SegmentIntersection} follows exactly from the dataset:
     * <ul>
     *     <li>unique: with X = A + t (B - A) = C + s (D - C), the segments cross if 0 &lt; t, s &lt; 1, touch if
     *     0 &le; t, s &le; 1 otherwise, and are disjoint if X lies beyond either segment;</li>
     *     <li>parallel: disjoint;</li>
     *     <li>coincident: the overlap of the projections of the segments on an axis along which they are not
     *     constant decides between overlapping (positive length), touching (a point) and disjoint (empty).</li>
     * </ul>
     * <p>Checks both {@link Predicates#segmentIntersection(double, double, double, double, double, double, double,
     * double)} and {@link Constructions#intersection(LineSegment, LineSegment)}.</p>
     */
    @Test
    public void segmentClassification() {
        List<String> failures = new ArrayList<>();
        Set<SegmentIntersection> seen = new HashSet<>();
        for (LineCase c : CASES) {
            double[] p = c.xy();
            SegmentIntersection expected = expectedSegmentIntersection(c);
            seen.add(expected);
            SegmentIntersection byPredicate = Predicates.segmentIntersection(p[0], p[1], p[2], p[3], p[4], p[5],
                    p[6], p[7]);
            SegmentIntersection byConstruction = Constructions.intersection(segment(p, 0), segment(p, 4)).kind();
            if (byPredicate != expected || byConstruction != expected) {
                failures.add(c.id() + ": expected " + expected + " but predicate gives " + byPredicate
                        + " and construction gives " + byConstruction);
            }
        }
        assertEquals(Set.of(SegmentIntersection.values()), seen);
        assertNoFailures(failures);
    }

    /**
     * For the crossing segments (families axes, thirds, mixed-fractions, midpoint, subnormal and wide-span),
     * {@link Constructions#crossingPoint(double, double, double, double, double, double, double, double)} and
     * {@link Constructions#intersection(LineSegment, LineSegment)} return the correctly rounded (to nearest, ties to
     * even) coordinates of the exact crossing point, independent of the order and the direction of the segments.
     * The check is independent of the implementation: the exact value must lie within half the gap to the
     * neighbouring double on its side, and in case of a tie the result must be even. In the midpoint family the
     * exact coordinates 2<sup>52</sup> + 1/2 are such a tie, and must round to 2<sup>52</sup>. An exact zero must
     * be returned as positive zero.
     */
    @Test
    public void crossingPointIsCorrectlyRounded() {
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (LineCase c : CASES) {
            if (expectedSegmentIntersection(c) != CROSSING) continue;
            checked++;
            double[] p = c.xy();
            double[] xy = Constructions.crossingPoint(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            checkRounded(failures, c, "crossingPoint X", xy[0], c.x());
            checkRounded(failures, c, "crossingPoint Y", xy[1], c.y());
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
        assertEquals(48, checked);
        assertNoFailures(failures);
    }

    /**
     * In the endpoint family the segments share an endpoint, so they touch, and
     * {@link Constructions#intersection(LineSegment, LineSegment)} returns that endpoint exactly: (2, -3).
     */
    @Test
    public void touchingPointIsExact() {
        List<String> failures = new ArrayList<>();
        List<LineCase> touching = cases(c -> c.family().equals("endpoint"));
        assertEquals(8, touching.size());
        for (LineCase c : touching) {
            double[] p = c.xy();
            SegmentIntersectionResult<C2D> result = Constructions.intersection(segment(p, 0), segment(p, 4));
            C2D point = result.point().orElse(null);
            if (result.kind() != TOUCHING || point == null || point.getX() != 2 || point.getY() != -3) {
                failures.add(c.id() + ": expected touching at (2, -3) but got " + result);
            }
        }
        assertNoFailures(failures);
    }

    /**
     * When the lines intersect outside the segments (families outside and near-parallel),
     * {@link Constructions#crossingPoint(double, double, double, double, double, double, double, double)} rejects the
     * input with an {@link IllegalArgumentException}: it only constructs crossings of segments.
     */
    @Test
    public void crossingPointRejectsNonCrossing() {
        List<String> failures = new ArrayList<>();
        List<LineCase> outside = cases(c -> c.family().equals("outside") || c.family().equals("near-parallel"));
        assertEquals(16, outside.size());
        for (LineCase c : outside) {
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

    private static List<LineCase> cases(Predicate<LineCase> filter) {
        return CASES.stream().filter(filter).collect(Collectors.toList());
    }

    private static void assertNoFailures(List<String> failures) {
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static LineSegment<C2D> segment(double[] p, int offset) {
        return new LineSegment<>(new C2D(p[offset], p[offset + 1]), new C2D(p[offset + 2], p[offset + 3]));
    }

    private static Rational[] exact(double[] p) {
        Rational[] r = new Rational[p.length];
        for (int i = 0; i < p.length; i++) r[i] = Rational.of(p[i]);
        return r;
    }

    // the exact sign of (b - a) x (d - c)
    private static int cross(Rational ax, Rational ay, Rational bx, Rational by,
                             Rational cx, Rational cy, Rational dx, Rational dy) {
        return bx.subtract(ax).multiply(dy.subtract(cy)).subtract(by.subtract(ay).multiply(dx.subtract(cx)))
                .signum();
    }

    private static void expectCrossingOrientation(List<String> failures, LineCase c, String reference, int expected,
                                                  double ax, double ay, double bx, double by) {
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

    private static SegmentIntersection expectedSegmentIntersection(LineCase c) {
        Rational[] p = exact(c.xy());
        switch (c.kind()) {
            case "parallel":
                return DISJOINT;
            case "coincident": {
                // project on an axis along which segment A-B is not constant
                int axis = p[0].equals(p[2]) ? 1 : 0;
                Rational a = p[axis], b = p[2 + axis], cc = p[4 + axis], d = p[6 + axis];
                Rational lo = max(min(a, b), min(cc, d));
                Rational hi = min(max(a, b), max(cc, d));
                int overlap = hi.compareTo(lo);
                return overlap > 0 ? OVERLAPPING : overlap == 0 ? TOUCHING : DISJOINT;
            }
            default: {
                Rational t = parameter(p[0], p[1], p[2], p[3], c.x(), c.y());
                Rational s = parameter(p[4], p[5], p[6], p[7], c.x(), c.y());
                if (strictlyInside(t) && strictlyInside(s)) return CROSSING;
                if (inside(t) && inside(s)) return TOUCHING;
                return DISJOINT;
            }
        }
    }

    // t such that x = a + t (b - a), for x on the line a-b
    private static Rational parameter(Rational ax, Rational ay, Rational bx, Rational by, Rational x, Rational y) {
        return ax.equals(bx) ? y.subtract(ay).divide(by.subtract(ay)) : x.subtract(ax).divide(bx.subtract(ax));
    }

    private static boolean strictlyInside(Rational t) {
        return t.signum() > 0 && t.compareTo(Rational.of(1)) < 0;
    }

    private static boolean inside(Rational t) {
        return t.signum() >= 0 && t.compareTo(Rational.of(1)) <= 0;
    }

    private static Rational min(Rational a, Rational b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    private static Rational max(Rational a, Rational b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static boolean sameDouble(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    // independent check that r is the correctly rounded (to nearest, ties to even) value of exact
    private static void checkRounded(List<String> failures, LineCase c, String what, double r, Rational exact) {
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
