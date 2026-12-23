package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.GeographicOverlay.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicOverlayTest {

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    private static final Polygon<G2D> SQUARE = box(0, 0, 10, 10);

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test
    public void overlappingSquares() {
        Polygon<G2D> other = box(5, -5, 15, 5);
        checkIdentities(SQUARE, other);
        Geometry<G2D> intersection = checked(intersection(SQUARE, other));
        assertTrue(intersection instanceof Polygon);
        Geometry<G2D> union = checked(union(SQUARE, other));
        assertTrue(union instanceof Polygon);
        assertEquals(0, ((Polygon<G2D>) union).getNumInteriorRing());
    }

    @Test
    public void disjointSquares() {
        Polygon<G2D> other = box(20, 0, 30, 10);
        Geometry<G2D> union = checked(union(SQUARE, other));
        assertTrue(union instanceof MultiPolygon);
        assertEquals(2, count(union));
        Geometry<G2D> intersection = intersection(SQUARE, other);
        assertTrue(intersection.isEmpty());
        assertTrue(intersection instanceof Polygon);
        assertTrue(GeographicRelate.equalsTopologically(SQUARE, difference(SQUARE, other)));
        checkIdentities(SQUARE, other);
    }

    /**
     * Operands that are disjoint, and closer than the snap radius: the operation is decided on the input, not on
     * the snap rounded operands, which coincide here over 111 km.
     */
    @Test
    public void disjointOperandsWithinTheSnapRadius() {
        LineString<G2D> equator = linestring(WGS84, g(-1, 0), g(1, 0));
        LineString<G2D> north = linestring(WGS84, g(-.5, 1e-14), g(.5, 1e-14));
        assertTrue(GeographicRelate.disjoint(equator, north));
        for (int order = 0; order < 2; order++) {
            Geometry<G2D> a = order == 0 ? equator : north, b = order == 0 ? north : equator;
            Geometry<G2D> intersection = intersection(a, b);
            assertTrue(intersection.isEmpty());
            assertTrue(intersection instanceof LineString);
            assertEquals(WGS84, intersection.getCoordinateReferenceSystem());
            assertEquals(a, difference(a, b));
            assertEquals(union(a, b), symDifference(a, b));
            assertTrue(GeographicRelate.equalsTopologically(a, difference(a, b)));
        }
        // a point just off a line, and just off a polygon
        Point<G2D> off = pt(0, 1e-14);
        assertTrue(intersection(equator, off).isEmpty());
        assertTrue(intersection(off, equator) instanceof Point);
        assertEquals(off, difference(off, equator));
        assertEquals(equator, difference(equator, off));
        Polygon<G2D> south = box(-1, -1, 1, 0);
        assertTrue(GeographicRelate.disjoint(south, north));
        assertTrue(intersection(south, north).isEmpty());
        assertEquals(north, difference(north, south));
        assertTrue(GeographicRelate.equalsTopologically(south, difference(south, north)));
        // operands that touch are not disjoint: the general path
        assertEquals(pt(0, 0), intersection(equator, pt(0, 0)));
        assertEquals(linestring(WGS84, g(-1, 0), g(1, 0)), intersection(south, equator));
        // an empty operand
        assertEquals(equator, difference(equator, Geometries.mkEmptyLineString(WGS84)));
        assertTrue(intersection(equator, Geometries.mkEmptyPolygon(WGS84)).isEmpty());
    }

    @Test
    public void squaresSharingAMeridianAndTheEquator() {
        // the shared side lies on the meridian 10, the bottoms on the equator
        Polygon<G2D> right = box(10, 0, 20, 10);
        Geometry<G2D> union = checked(union(SQUARE, right));
        assertTrue(union instanceof Polygon);
        Polygon<G2D> expected = polygon(WGS84, ring(g(0, 0), g(10, 0), g(20, 0), g(20, 10), g(10, 10), g(0, 10),
                g(0, 0)));
        assertTrue(GeographicRelate.equalsTopologically(expected, union));
        // their intersection is the shared side
        Geometry<G2D> intersection = checked(intersection(SQUARE, right));
        assertTrue(GeographicRelate.equalsTopologically(linestring(WGS84, g(10, 0), g(10, 10)), intersection));
        // a square on the equator, overlapping half of the bottom side
        Polygon<G2D> below = box(5, -10, 15, 0);
        Geometry<G2D> shared = checked(intersection(SQUARE, below));
        assertTrue(GeographicRelate.equalsTopologically(linestring(WGS84, g(5, 0), g(10, 0)), shared));
        checkIdentities(SQUARE, right);
        checkIdentities(SQUARE, below);
    }

    @Test
    public void aSquareAndItsComplement() {
        Polygon<G2D> outside = Reverse.of(SQUARE);
        try {
            union(SQUARE, outside);
            fail("the union is the whole ellipsoid");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("whole ellipsoid"));
        }
        try {
            symDifference(SQUARE, outside);
            fail("the symmetric difference is the whole ellipsoid");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        // they share their boundary
        Geometry<G2D> intersection = checked(intersection(SQUARE, outside));
        assertTrue(intersection instanceof LineString);
        assertTrue(GeographicRelate.equalsTopologically(SQUARE.getExteriorRing(), intersection));
        assertTrue(GeographicRelate.equalsTopologically(SQUARE, checked(difference(SQUARE, outside))));
        assertTrue(GeographicRelate.equalsTopologically(outside, checked(difference(outside, SQUARE))));
    }

    @Test
    public void resultsLargerThanAHemisphere() {
        Polygon<G2D> outside = Reverse.of(SQUARE);
        Polygon<G2D> other = box(5, 5, 15, 15);
        // the complement of the square, intersected with the other square, is the other square minus the square
        Geometry<G2D> a = checked(intersection(outside, other));
        Geometry<G2D> b = checked(difference(other, SQUARE));
        assertTrue(GeographicRelate.equalsTopologically(a, b));
        // the union of the complement and the other square is the complement of their difference
        Geometry<G2D> union = checked(union(outside, other));
        assertTrue(union instanceof Polygon);
        assertTrue(GeographicRelate.equalsTopologically(union, Reverse.of(checked(difference(SQUARE, other)))));
        assertEquals(4 * Math.PI - area(checked(difference(SQUARE, other))), area(union), 1e-9);
        checkIdentities(outside, other);
        // two complements
        checkIdentities(outside, Reverse.of(other));
    }

    @Test
    public void thePolygonThatContainsTheReferenceHasNoShell() {
        // complements of many small squares: their intersection is the sphere minus all of them, which contains
        // every reference position that is not in a square
        List<Polygon<G2D>> holes = new ArrayList<>();
        Geometry<G2D> result = null;
        for (int i = 0; i < 6; i++) {
            Polygon<G2D> hole = box(-170 + 60 * i, -60 + 20 * i, -165 + 60 * i, -55 + 20 * i);
            holes.add(hole);
            result = result == null ? Reverse.of(hole) : checked(intersection(result, Reverse.of(hole)));
        }
        assertTrue(result instanceof Polygon);
        assertEquals(5, ((Polygon<G2D>) result).getNumInteriorRing());
        double expected = 4 * Math.PI;
        for (Polygon<G2D> h : holes) expected -= area(h);
        assertEquals(expected, area(result), 1e-9);
    }

    @Test
    public void theExteriorRingIsTheOuterBoundary() {
        Polygon<G2D> big = box(0, 0, 30, 30), small = box(10, 10, 20, 20);
        Geometry<G2D> d = checked(difference(big, small));
        assertTrue(d instanceof Polygon);
        Polygon<G2D> p = (Polygon<G2D>) d;
        assertEquals(1, p.getNumInteriorRing());
        assertTrue(GeographicRelate.equalsTopologically(big.getExteriorRing(), p.getExteriorRing()));
        assertTrue(GeographicRelate.equalsTopologically(small.getExteriorRing(), p.getInteriorRingN(0)));
    }

    @Test
    public void aroundThePoleAndAcrossTheAntimeridian() {
        Polygon<G2D> cap = polygon(WGS84, ring(g(0, 80), g(90, 80), g(180, 80), g(-90, 80), g(0, 80)));
        Polygon<G2D> across = box(170, 70, -170, 85);
        checkIdentities(cap, across);
        Geometry<G2D> union = checked(union(cap, across));
        assertTrue(union instanceof Polygon);
        assertTrue(GeographicRelate.contains(union, pt(0, 90)));
        assertTrue(GeographicRelate.contains(union, pt(180, 72)));
        Geometry<G2D> intersection = checked(intersection(cap, across));
        assertTrue(GeographicRelate.contains(intersection, pt(180, 84)));
        assertFalse(GeographicRelate.intersects(intersection, pt(0, 90)));
        // a polygon across the antimeridian, around the south pole
        Polygon<G2D> south = polygon(WGS84, ring(g(170, -80), g(-170, -80), g(-170, -60), g(170, -60), g(170, -80)));
        checkIdentities(south, box(175, -70, -175, -50));
    }

    @Test
    public void linesAndPoints() {
        LineString<G2D> line = linestring(WGS84, g(-5, 5), g(15, 5));
        Geometry<G2D> inside = checked(intersection(line, SQUARE));
        assertTrue(inside instanceof LineString);
        assertEquals(2, inside.getNumPositions());
        Geometry<G2D> outside = checked(difference(line, SQUARE));
        assertTrue(outside instanceof MultiLineString);
        assertEquals(2, count(outside));
        Geometry<G2D> union = checked(union(SQUARE, line));
        assertTrue(union instanceof GeometryCollection);
        assertEquals(3, count(union));
        // the line keeps its direction
        assertEquals(-5, part(outside, 0).getPositionN(0).getCoordinate(0), 0);
        // points
        assertTrue(GeographicRelate.equalsTopologically(pt(5, 5), checked(intersection(pt(5, 5), SQUARE))));
        assertTrue(GeographicRelate.equalsTopologically(SQUARE, checked(union(SQUARE, pt(5, 5)))));
        assertTrue(checked(intersection(pt(20, 5), SQUARE)).isEmpty());
        assertTrue(GeographicRelate.equalsTopologically(pt(10, 5), checked(intersection(pt(10, 5), SQUARE))));
        Geometry<G2D> mixed = checked(union(SQUARE, pt(20, 5)));
        assertTrue(mixed instanceof GeometryCollection);
        // a point on the line
        assertTrue(GeographicRelate.equalsTopologically(pt(0, 0), checked(intersection(pt(0, 0),
                linestring(WGS84, g(-1, 0), g(1, 0))))));
        // crossing lines are noded
        Geometry<G2D> noded = checked(unaryUnion(multilinestring(WGS84, linestring(g(0, -1), g(0, 1)),
                linestring(g(-1, 0), g(1, 0)))));
        assertEquals(4, count(noded));
    }

    @Test
    public void unaryUnionOfOverlappingElements() {
        Geometry<G2D> collection = geometrycollection(SQUARE, box(5, 5, 15, 15), box(30, 0, 40, 10));
        Geometry<G2D> union = checked(unaryUnion(collection));
        assertTrue(union instanceof MultiPolygon);
        assertEquals(2, count(union));
        assertEquals(area(union(SQUARE, box(5, 5, 15, 15))) + area(box(30, 0, 40, 10)), area(union), 1e-12);
    }

    @Test
    public void nearlyCoincidentCopies() {
        Random random = new Random(3);
        for (int run = 0; run < 30; run++) {
            Polygon<G2D> p = star(random, -170 + 340 * random.nextDouble(), -60 + 120 * random.nextDouble(), 20,
                    10);
            double eps = Math.toDegrees(1e-15) * random.nextInt(5);
            Polygon<G2D> q = shifted(p, eps * random.nextGaussian(), eps * random.nextGaussian());
            checkIdentities(p, q);
        }
    }

    @Test
    public void randomStarPolygons() {
        Random random = new Random(5);
        for (int run = 0; run < 40; run++) {
            double cx = -180 + 360 * random.nextDouble(), cy = -70 + 140 * random.nextDouble();
            Polygon<G2D> p = star(random, cx, cy, 30, 15);
            Polygon<G2D> q = star(random, cx + 10 * random.nextGaussian(), cy + 5 * random.nextGaussian(), 30, 15);
            if (random.nextBoolean()) q = Reverse.of(q);
            checkIdentities(p, q);
        }
    }

    // ---------------------------------------------------------------------------------------------------------

    // a star shaped polygon, counterclockwise, with radius up to r degrees
    private static Polygon<G2D> star(Random random, double cx, double cy, int n, double r) {
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, d = r * (0.3 + 0.7 * random.nextDouble());
            double lat = Math.max(-89, Math.min(89, cy + d * Math.sin(a)));
            ps.add(g(wrap(cx + d * Math.cos(a) / Math.cos(Math.toRadians(cy))), lat));
        }
        ps.add(ps.get(0));
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }

    private static Polygon<G2D> shifted(Polygon<G2D> p, double dx, double dy) {
        List<G2D> ps = new ArrayList<>();
        for (G2D q : p.getExteriorRing().getPositions()) ps.add(g(wrap(q.getLon() + dx), q.getLat() + dy));
        ps.set(ps.size() - 1, ps.get(0));
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }

    private static double wrap(double lon) {
        return lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon;
    }

    private static Geometry<G2D> checked(Geometry<G2D> g) {
        assertTrue("invalid result: " + g, GeographicValidity.isValid(g));
        return g;
    }

    /**
     * Checks the validity of all results and the identities of their areas: |A u B| + |A n B| = |A| + |B|,
     * |A - B| = |A| - |A n B| and |A ^ B| = |A u B| - |A n B|
     */
    static void checkIdentities(Geometry<G2D> a, Geometry<G2D> b) {
        checked(a);
        checked(b);
        double i = area(checked(intersection(a, b))), u = area(checked(union(a, b)));
        double d = area(checked(difference(a, b))), e = area(checked(difference(b, a)));
        double s = area(checked(symDifference(a, b)));
        double tolerance = 1e-9;
        assertEquals(area(a) + area(b), u + i, tolerance);
        assertEquals(area(a) - i, d, tolerance);
        assertEquals(area(b) - i, e, tolerance);
        assertEquals(u - i, s, tolerance);
        assertEquals(i, area(checked(intersection(b, a))), tolerance);
        assertEquals(u, area(checked(union(b, a))), tolerance);
    }

    /**
     * The area of the polygons of the geometry on the unit sphere of normals: the region to the left of each ring,
     * in floating point
     */
    static double area(Geometry<?> geometry) {
        if (geometry.isEmpty()) return 0;
        if (geometry instanceof Polygon) {
            Polygon<?> p = (Polygon<?>) geometry;
            double area = areaLeft(p.getExteriorRing());
            for (int i = 0; i < p.getNumInteriorRing(); i++) {
                // minus the region to the right of the hole
                area -= 4 * Math.PI - areaLeft(p.getInteriorRingN(i));
            }
            return area;
        }
        double area = 0;
        if (geometry instanceof AbstractGeometryCollection) {
            for (int i = 0; i < count(geometry); i++) {
                area += area(part(geometry, i));
            }
        }
        return area;
    }

    private static double areaLeft(LinearRing<?> ring) {
        List<NVector> vs = new ArrayList<>();
        for (int i = 0; i + 1 < ring.getNumPositions(); i++) {
            Position p = ring.getPositionN(i);
            vs.add(NVector.of(p.getCoordinate(0), p.getCoordinate(1)));
        }
        double area = GeographicOverlayResult.areaLeft(vs);
        if (area > 1e-9 && area < 4 * Math.PI - 1e-9) return area;
        // a sliver or the complement of one: decided exactly, with a position off the ring
        vs.add(vs.get(0));
        NVector[] closed = vs.toArray(new NVector[0]);
        NVector probe = Walks.reference(p -> {
            for (int i = 0; i + 1 < closed.length; i++) {
                if (EllipsoidPredicates.onEdge(closed[i], closed[i + 1], p)) return true;
            }
            return false;
        });
        boolean big = GeographicRelateComputer.leftOf(closed, probe) == 1;
        double small = area < 1 ? area : area - 4 * Math.PI;   // in (-1e-9, 1e-9)
        return big ? 4 * Math.PI + Math.min(small, 0) : Math.max(small, 0);
    }

    private static int count(Geometry<?> g) {
        return g instanceof AbstractGeometryCollection ? ((AbstractGeometryCollection<?, ?>) g).getNumGeometries() : 1;
    }

    private static Geometry<?> part(Geometry<?> g, int i) {
        return ((AbstractGeometryCollection<?, ?>) g).getGeometryN(i);
    }

    // ---- the result is selected on the exact arrangement, and only what is selected is rounded -------------------

    private static LineString<G2D> line(double... lonLat) {
        List<G2D> positions = new ArrayList<>();
        for (int i = 0; i < lonLat.length; i += 2) positions.add(g(lonLat[i], lonLat[i + 1]));
        return linestring(WGS84, positions.toArray(new G2D[0]));
    }

    /**
     * Two lines at 4.4 nm on either side of the equator, and a part of the equator that starts between them. The
     * part of the equator that remains starts 222 km further, so the result has three components. The start that
     * is taken away lies within the snap radius of both lines; it is not rounded, so it cannot join them.
     */
    @Test
    public void partsThatAreNotInTheResultDoNotJoinItsComponents() {
        LineString<G2D> north = line(-1, 4e-14, 1, 4e-14), south = line(-1, -4e-14, 1, -4e-14);
        Geometry<G2D> expected = multilinestring(north, south, line(2, 0, 3, 0));
        assertEquals(expected, difference(multilinestring(north, south, line(0, 0, 3, 0)), line(0, 0, 2, 0)));
        // the control: with another start, the selected geometry is the same, and so is the result
        assertEquals(expected, difference(multilinestring(north, south, line(1.5, 0, 3, 0)), line(1.5, 0, 2, 0)));
    }

    /**
     * Geometry that is not in the result leaves no trace in it: no vertex where it crosses or touches the result.
     */
    @Test
    public void geometryThatIsNotSelectedDoesNotChangeTheResult() {
        LineString<G2D> bent = line(0, 0, 1, 0.2, 1, 1);
        assertEquals(bent, difference(bent, line(0.5, -1, 0.4, 1)));
        assertEquals(bent, difference(bent, pt(1, 0.5)));
        assertEquals(bent, union(bent, pt(1, 0.5)));
        Polygon<G2D> square = box(0, 0, 1, 1);
        assertEquals(square, difference(square, line(-1, 0.3, 2, 0.6)));
        assertEquals(square, union(square, line(0.2, 0.3, 0.8, 0.6)));
        // the part of the line outside the polygon ends on its boundary, which gets that vertex
        Geometry<G2D> u = union(square, line(0.5, 0.5, 2, 0.5));
        assertTrue(u instanceof GeometryCollection);
        assertTrue(GeographicValidity.isValid(u));
        // the same cut, with different ends beyond it: the same result
        Geometry<G2D> cut = difference(line(-1, 0.3, 1, 0.1), polygon(WGS84, ring(g(0.1, -1), g(2, -1), g(2, 1),
                g(0.3, 1), g(0.1, -1))));
        assertEquals(cut, difference(line(-1, 0.3, 1, 0.1, 1.5, 0.7), polygon(WGS84, ring(g(0.1, -1), g(3, -1),
                g(2.5, 1.5), g(0.3, 1), g(0.1, -1)))));
        assertEquals(2, cut.getNumPositions());
        assertEquals(g(-1, 0.3), cut.getPositionN(0));
    }

    /**
     * An edge of nearly a half turn, cut just before its end: the site of the cut can lie at the antipode of the
     * start. The part that remains is cut in two, a quarter turn from its start.
     */
    @Test
    public void anEdgeOfNearlyAHalfTurnCutNearItsEnd() {
        LineString<G2D> line = line(-179.951, 0, 0.04900000000000659, 0);
        Polygon<G2D> polygon = polygon(WGS84, ring(g(0.04900000000000659, 0.00001), g(0.04900000000000658, -1),
                g(1, -1), g(1, 1), g(0.04900000000000659, 0.00001)));
        Geometry<G2D> d = difference(line, polygon);
        assertTrue(GeographicValidity.isValid(d));
        assertEquals(3, d.getNumPositions());
        assertEquals(g(-179.951, 0), d.getPositionN(0));
        assertEquals(-89.951, d.getPositionN(1).getLon(), 1e-13);
        assertEquals(0, d.getPositionN(1).getLat(), 0);
        assertEquals(0.049, d.getPositionN(2).getLon(), 1e-13);
        // what the polygon keeps of the line is shorter than the snap radius, and collapses
        assertTrue(intersection(line, polygon).isEmpty());
    }

    @Test
    public void mixedCollectionsWithDisjointLines() {
        LineString<G2D> equator = line(-1, 0, 1, 0), north = line(-.5, 1e-14, .5, 1e-14);
        Geometry<G2D> a = geometrycollection(equator, pt(5, 5)), b = geometrycollection(north, pt(5, 5));
        assertEquals(pt(5, 5), intersection(a, b));
        assertEquals(pt(5, 5), intersection(b, a));
        assertEquals(equator, difference(a, b));
        assertEquals(north, difference(b, a));
        // both lines are in the symmetric difference and in the union, and there they are rounded together: the
        // equator passes within the snap radius of the ends of the other line, and snaps onto them
        assertEquals(union(equator, north), symDifference(a, b));
        Geometry<G2D> u = union(a, b);
        assertTrue(GeographicValidity.isValid(u));
        assertTrue(GeographicRelate.equalsTopologically(u, geometrycollection(union(equator, north), pt(5, 5))));
    }

    @Test
    public void aCrossingPointGetsTheMeasuresOfTheFirstOperand() {
        org.geolatte.geom.crs.CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(
                org.geolatte.geom.crs.Units.METER, G3D.class);
        LineString<G3D> a = linestring(crs, g(0, 0, 10), g(1, 1, 20));
        LineString<G3D> b = linestring(crs, g(0, 1, 5), g(1, 0, 7));
        Geometry<G3D> x = intersection(a, b);
        assertTrue(x instanceof Point);
        assertEquals(15, x.getPositionN(0).getHeight(), 1e-3);
        assertEquals(6, intersection(b, a).getPositionN(0).getHeight(), 1e-3);
    }
}
