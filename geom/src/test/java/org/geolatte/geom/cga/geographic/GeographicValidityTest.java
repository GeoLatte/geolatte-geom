package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.cga.geographic.GeographicValidity.Problem;
import org.geolatte.geom.crs.CrsRegistry;
import org.geolatte.geom.crs.GeographicCoordinateReferenceSystem;
import org.junit.Test;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicValidityTest {

    private static final LinearRingToken<G2D> SQUARE = ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0));
    private static final LinearRingToken<G2D> SQUARE_CW = ring(g(0, 0), g(0, 10), g(10, 10), g(10, 0), g(0, 0));
    private static final LinearRingToken<G2D> HOLE = ring(g(2, 2), g(2, 8), g(8, 8), g(8, 2), g(2, 2));
    private static final LinearRingToken<G2D> HOLE_CCW = ring(g(2, 2), g(8, 2), g(8, 8), g(2, 8), g(2, 2));

    private static Problem problem(Geometry<G2D> geometry) {
        return GeographicValidity.of(geometry).getProblem();
    }

    @Test
    public void validGeometries() {
        assertEquals(Problem.NONE, problem(polygon(WGS84, SQUARE)));
        // a clockwise ring: the complement of the square, larger than a hemisphere
        assertEquals(Problem.NONE, problem(polygon(WGS84, SQUARE_CW)));
        assertEquals(Problem.NONE, problem(polygon(WGS84, SQUARE, HOLE)));
        // the complement of the square, with a hole far away
        assertEquals(Problem.NONE, problem(polygon(WGS84, SQUARE_CW,
                ring(g(100, 0), g(100, 10), g(110, 10), g(110, 0), g(100, 0)))));
        // a hemisphere, and a cap around the pole with a hole around the pole
        assertEquals(Problem.NONE, problem(polygon(WGS84, ring(g(0, 0), g(90, 0), g(180, 0), g(-90, 0), g(0, 0)))));
        assertEquals(Problem.NONE, problem(polygon(WGS84,
                ring(g(0, 60), g(90, 60), g(180, 60), g(-90, 60), g(0, 60)),
                ring(g(0, 80), g(-90, 80), g(180, 80), g(90, 80), g(0, 80)))));
        // a polygon in the hole of another one, and two that touch in a vertex
        assertEquals(Problem.NONE, problem(multipolygon(polygon(WGS84, SQUARE, HOLE),
                polygon(WGS84, ring(g(4, 4), g(6, 4), g(6, 6), g(4, 6), g(4, 4))))));
        assertEquals(Problem.NONE, problem(multipolygon(polygon(WGS84, SQUARE),
                polygon(WGS84, ring(g(10, 10), g(20, 10), g(20, 20), g(10, 20), g(10, 10))))));
        // a hole that touches the shell in one vertex
        assertEquals(Problem.NONE, problem(polygon(WGS84, SQUARE, ring(g(0, 0), g(2, 8), g(8, 8), g(0, 0)))));
        assertEquals(Problem.NONE, problem(linestring(WGS84, g(0, 0), g(10, 0), g(0, 0))));
        assertEquals(Problem.NONE, problem(new Polygon<G2D>(WGS84)));
    }

    @Test
    public void holesMustLieInsideTheShell() {
        // a counterclockwise hole removes everything but its inside: that is not inside the square
        assertEquals(Problem.HOLE_OUTSIDE_SHELL, problem(polygon(WGS84, SQUARE, HOLE_CCW)));
        // a hole elsewhere
        assertEquals(Problem.HOLE_OUTSIDE_SHELL, problem(polygon(WGS84, SQUARE,
                ring(g(100, 0), g(100, 10), g(110, 10), g(110, 0), g(100, 0)))));
        // two holes, one in the other
        assertEquals(Problem.NESTED_HOLES, problem(polygon(WGS84, SQUARE, HOLE,
                ring(g(4, 4), g(4, 6), g(6, 6), g(6, 4), g(4, 4)))));
    }

    @Test
    public void polygonsOfAMultipolygonMustNotOverlap() {
        assertEquals(Problem.NESTED_SHELLS, problem(multipolygon(polygon(WGS84, SQUARE),
                polygon(WGS84, ring(g(4, 4), g(6, 4), g(6, 6), g(4, 6), g(4, 4))))));
        // two complements of squares overlap almost everywhere
        assertEquals(Problem.NESTED_SHELLS, problem(multipolygon(polygon(WGS84, SQUARE_CW),
                polygon(WGS84, ring(g(100, 0), g(100, 10), g(110, 10), g(110, 0), g(100, 0))))));
        // a square and its complement share their boundary
        assertEquals(Problem.SELF_INTERSECTION, problem(multipolygon(polygon(WGS84, SQUARE),
                polygon(WGS84, SQUARE_CW))));
        // crossing squares
        assertEquals(Problem.SELF_INTERSECTION, problem(multipolygon(polygon(WGS84, SQUARE),
                polygon(WGS84, ring(g(5, 5), g(15, 5), g(15, 15), g(5, 15), g(5, 5))))));
    }

    @Test
    public void ringsMustBeSimpleAndNotCross() {
        assertEquals(Problem.RING_SELF_INTERSECTION,
                problem(polygon(WGS84, ring(g(0, 0), g(10, 10), g(10, 0), g(0, 10), g(0, 0)))));
        // a ring that touches itself
        assertEquals(Problem.RING_SELF_INTERSECTION,
                problem(polygon(WGS84, ring(g(0, 0), g(10, 0), g(5, 5), g(10, 10), g(0, 10), g(5, 5), g(0, 0)))));
        // a hole that touches the shell in two vertices: the interior is disconnected
        assertEquals(Problem.DISCONNECTED_INTERIOR,
                problem(polygon(WGS84, SQUARE, ring(g(0, 0), g(5, 8), g(10, 10), g(8, 2), g(0, 0)))));
        // two polygons that cross in two vertices of both: the edges only touch, but the rings cross
        assertEquals(Problem.SELF_INTERSECTION, problem(multipolygon(polygon(WGS84, SQUARE),
                polygon(WGS84, ring(g(0, 0), g(12, -2), g(10, 10), g(0, 0))))));
    }

    @Test
    public void coordinatesAndEdges() {
        assertEquals(Problem.ANTIPODAL_EDGE, problem(linestring(WGS84, g(0, 0), g(180, 0))));
        assertEquals(Problem.ANTIPODAL_EDGE, problem(linestring(WGS84, g(10, 90), g(10, -90))));
        assertEquals(Problem.TOO_FEW_POINTS, problem(linestring(WGS84, g(0, 90), g(45, 90))));
        assertEquals(Problem.TOO_FEW_POINTS, problem(polygon(WGS84, ring(g(0, 0), g(10, 0), g(0, 0), g(0, 0)))));
        assertEquals(Problem.INVALID_COORDINATE, problem(point(WGS84, g(0, 95))));
        assertEquals(Problem.INVALID_COORDINATE, problem(linestring(WGS84, g(0, 0), g(Double.NaN, 0))));
        // across the antimeridian, with -180 and 180 as the same position
        assertEquals(Problem.NONE, problem(polygon(WGS84,
                ring(g(180, 0), g(-170, 0), g(-170, 10), g(170, 10), g(170, 0), g(-180, 0), g(180, 0)))));
        GeographicValidity v = GeographicValidity.of(linestring(WGS84, g(0, 0), g(180, 0)));
        assertFalse(v.isValid());
        assertEquals(0, v.getLon(), 0);
        assertEquals(0, v.getLat(), 0);
    }

    @Test
    public void theComplementOfAValidPolygonIsValid() {
        Polygon<G2D> p = polygon(WGS84, SQUARE, HOLE);
        assertTrue(GeographicValidity.isValid(p));
        // reversing all rings gives the closure of the complement: the hole and the outside of the square, which
        // is not a polygon with one exterior ring
        assertFalse(GeographicValidity.isValid(Reverse.of(p)));
        assertTrue(GeographicValidity.isValid(multipolygon(polygon(WGS84, SQUARE_CW), polygon(WGS84, HOLE_CCW))));
    }

    @Test(expected = IllegalArgumentException.class)
    public void requiresDegrees() {
        GeographicCoordinateReferenceSystem<G2D> ntf = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        GeographicValidity.isValid(point(ntf, g(1, 1)));
    }
}
