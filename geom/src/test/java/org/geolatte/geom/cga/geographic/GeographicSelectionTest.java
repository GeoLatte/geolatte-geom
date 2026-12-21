package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.G2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.LineString;
import org.geolatte.geom.Point;
import org.geolatte.geom.Polygon;
import org.geolatte.geom.cga.Overlay.Operation;
import org.junit.Test;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

/**
 * The cells of the exact arrangement that an overlay operation selects, before anything is rounded
 */
public class GeographicSelectionTest {

    private static GeographicSelection select(Geometry<G2D> a, Geometry<G2D> b, Operation op) {
        return GeographicSelection.of(GeographicElements.of(a), GeographicElements.of(b), op);
    }

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static Polygon<G2D> square(double x, double y, double size) {
        return polygon(WGS84, ring(g(x, y), g(x + size, y), g(x + size, y + size), g(x, y + size), g(x, y)));
    }

    private static void assertCells(GeographicSelection s, int boundaryEdges, int lineEdges, int points) {
        assertEquals("boundary edges", boundaryEdges, s.boundaryEdges);
        assertEquals("line edges", lineEdges, s.lineEdges);
        assertEquals("points", points, s.points.size());
    }

    @Test
    public void mixedCollectionsWithACommonPointSelectThatPointOnly() {
        // the lines pass at 6 nm from each other, without touching
        LineString<G2D> equator = linestring(WGS84, g(-1, 0), g(1, 0));
        LineString<G2D> north = linestring(WGS84, g(-0.5, 5e-14), g(0.5, 5e-14));
        Geometry<G2D> a = geometrycollection(equator, pt(5, 5));
        Geometry<G2D> b = geometrycollection(north, pt(5, 5));
        GeographicSelection s = select(a, b, Operation.INTERSECTION);
        assertCells(s, 0, 0, 1);
        assertTrue(s.runs.isEmpty());
        assertEquals(NVector.of(5, 5), s.points.get(0).vertex);
        // nothing of b is in the difference, which keeps a whole
        s = select(a, b, Operation.DIFFERENCE);
        assertCells(s, 0, 1, 0);
        assertEquals(1, s.runs.size());
    }

    @Test
    public void disjointOperandsSelectNothingInCommon() {
        GeographicSelection s = select(square(0, 0, 1), square(5, 5, 1), Operation.INTERSECTION);
        assertTrue(s.isEmpty());
        assertFalse(s.everywhere);
        assertCells(select(square(0, 0, 1), square(5, 5, 1), Operation.UNION), 2, 0, 0);
    }

    @Test
    public void aSharedBoundaryIsALineOfTheIntersection() {
        // the squares share the meridian 1, from latitude 0 to 1
        Polygon<G2D> west = square(0, 0, 1);
        Polygon<G2D> east = polygon(WGS84, ring(g(1, 0), g(2, 0), g(2, 1), g(1, 1), g(1, 0)));
        GeographicSelection s = select(west, east, Operation.INTERSECTION);
        assertCells(s, 0, 1, 0);
        assertEquals(1, s.runs.size());
        assertEquals(GeographicSelection.LINE, s.runs.get(0).role);
        // no input line runs along it
        assertEquals(0, s.runs.get(0).direction);
        // in the union it is covered, and the rest of both rings is the boundary (the ring of the first square is
        // also split at its first vertex)
        s = select(west, east, Operation.UNION);
        assertCells(s, 3, 0, 0);
        for (GeographicSelection.Run run : s.runs) assertEquals(GeographicSelection.LEFT, run.role);
        // the difference keeps its whole boundary: the shared part bounds it too
        s = select(west, east, Operation.DIFFERENCE);
        assertCells(s, 3, 0, 0);
        // seen from the second square, the shared part has the result on its right
        s = select(east, west, Operation.DIFFERENCE);
        assertCells(s, 2, 0, 0);
    }

    @Test
    public void polygonsThatTouchInAPointSelectThatPoint() {
        GeographicSelection s = select(square(0, 0, 1), square(1, 1, 1), Operation.INTERSECTION);
        assertCells(s, 0, 0, 1);
        assertEquals(NVector.of(1, 1), s.points.get(0).vertex);
    }

    @Test
    public void aBentLineIsOneRunThroughItsBend() {
        LineString<G2D> bent = linestring(WGS84, g(0, 0), g(1, 0), g(1, 1));
        GeographicSelection s = select(bent, square(-1, -1, 3), Operation.INTERSECTION);
        assertCells(s, 0, 1, 0);
        assertEquals(1, s.runs.size());
        GeographicSelection.Run run = s.runs.get(0);
        assertEquals(2, run.segments());
        assertTrue(run.fromAtVertex && run.toAtVertex);
        assertEquals(1, run.direction);
    }

    @Test
    public void aCrossingWithGeometryThatIsNotSelectedDoesNotEndARun() {
        // the second line crosses the first segment of the bent line; the difference is the whole bent line
        LineString<G2D> bent = linestring(WGS84, g(0, 0), g(1, 0), g(1, 1));
        LineString<G2D> crossing = linestring(WGS84, g(0.5, -1), g(0.5, 1));
        GeographicSelection s = select(bent, crossing, Operation.DIFFERENCE);
        assertCells(s, 0, 2, 0);
        assertEquals(1, s.runs.size());
        GeographicSelection.Run run = s.runs.get(0);
        assertEquals(0, run.first);
        assertEquals(1, run.last);
        assertTrue(run.fromAtVertex && run.toAtVertex);
        // in the union the crossing point is where four lines of the result meet
        s = select(bent, crossing, Operation.UNION);
        assertCells(s, 0, 4, 0);
        assertEquals(4, s.runs.size());
        // and it is all there is of the intersection: a crossing point, which is not a vertex
        s = select(bent, crossing, Operation.INTERSECTION);
        assertCells(s, 0, 0, 1);
        assertNull(s.points.get(0).vertex);
    }

    @Test
    public void coincidentPartsTraversedInReverseAreSelectedOnce() {
        LineString<G2D> east = linestring(WGS84, g(0, 0), g(3, 0));
        LineString<G2D> west = linestring(WGS84, g(2, 0), g(1, 0));
        GeographicSelection s = select(west, east, Operation.INTERSECTION);
        assertCells(s, 0, 1, 0);
        assertEquals(1, s.runs.size());
        // the first input line along it is the one of the first operand
        GeographicSelection.Run run = s.runs.get(0);
        NVector start = run.direction > 0 ? run.from.vertex : run.to.vertex;
        assertEquals(NVector.of(2, 0), start);
        // the difference is the two parts of the long line outside the short one
        s = select(east, west, Operation.DIFFERENCE);
        assertCells(s, 0, 2, 0);
        assertEquals(2, s.runs.size());
    }

    @Test
    public void threeLinesThroughOnePointMeetInOneNode() {
        // by symmetry all three pass through (0, 0), which is a vertex of none
        LineString<G2D> l1 = linestring(WGS84, g(-1, -1), g(1, 1));
        LineString<G2D> l2 = linestring(WGS84, g(-1, 1), g(1, -1));
        LineString<G2D> l3 = linestring(WGS84, g(-1, 0), g(1, 0));
        GeographicSelection s = select(l1, geometrycollection(l2, l3), Operation.UNION);
        assertCells(s, 0, 6, 0);
        assertEquals(6, s.runs.size());
        GeographicRelateComputer.Node node = s.runs.get(0).to;
        for (GeographicSelection.Run run : s.runs) assertSame(node, run.fromAtVertex ? run.to : run.from);
        s = select(l1, geometrycollection(l2, l3), Operation.INTERSECTION);
        assertCells(s, 0, 0, 1);
        assertSame(node.vertex, s.points.get(0).vertex);
    }

    @Test
    public void overlappingCollectionsSelectTheBoundaryOfTheirUnion() {
        Geometry<G2D> a = geometrycollection(square(0, 0, 2), square(1, 1, 2));
        Geometry<G2D> b = geometrycollection(square(1, 0, 2));
        GeographicSelection s = select(a, b, Operation.UNION);
        assertEquals(0, s.lineEdges);
        assertEquals(0, s.points.size());
        for (GeographicSelection.Run run : s.runs) assertNotEquals(GeographicSelection.LINE, run.role);
        // every point of b is in a
        s = select(b, a, Operation.DIFFERENCE);
        assertFalse(s.isEmpty());
        s = select(geometrycollection(square(1, 0.5, 1)), a, Operation.DIFFERENCE);
        assertTrue(s.isEmpty());
        assertFalse(s.everywhere);
    }

    @Test
    public void aLineMinusAPointOnItKeepsTheLineWhole() {
        // the result is closed, so it contains the point
        LineString<G2D> line = linestring(WGS84, g(-1, 0), g(1, 0));
        GeographicSelection s = select(line, pt(0, 0), Operation.DIFFERENCE);
        assertCells(s, 0, 2, 0);
        assertEquals(1, s.runs.size());
        assertTrue(s.runs.get(0).fromAtVertex && s.runs.get(0).toAtVertex);
    }

    @Test
    public void aPolygonAndItsComplementCoverTheEllipsoid() {
        Polygon<G2D> polygon = square(0, 0, 1);
        Polygon<G2D> complement = polygon(WGS84, ring(g(0, 0), g(0, 1), g(1, 1), g(1, 0), g(0, 0)));
        GeographicSelection s = select(polygon, complement, Operation.UNION);
        assertCells(s, 0, 0, 0);
        assertTrue(s.runs.isEmpty());
        assertTrue(s.everywhere);
        s = select(polygon, complement, Operation.INTERSECTION);
        // the ring, once: its four edges, which end at the vertices
        assertCells(s, 0, 4, 0);
        assertFalse(s.everywhere);
        assertEquals(4, s.runs.size());
    }
}
