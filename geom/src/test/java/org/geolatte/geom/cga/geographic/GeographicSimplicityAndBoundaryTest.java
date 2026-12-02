package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.junit.Test;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicSimplicityAndBoundaryTest {

    @Test
    public void simplicity() {
        assertTrue(GeographicSimplicity.isSimple(linestring(WGS84, g(0, 0), g(10, 0), g(10, 10))));
        assertFalse(GeographicSimplicity.isSimple(linestring(WGS84, g(0, 0), g(10, 10), g(10, 0), g(0, 10))));
        // closed, and turning back
        assertTrue(GeographicSimplicity.isSimple(linestring(WGS84, g(0, 0), g(10, 0), g(10, 10), g(0, 0))));
        assertFalse(GeographicSimplicity.isSimple(linestring(WGS84, g(0, 0), g(10, 0), g(5, 0))));
        // through the pole twice, at different longitudes
        assertFalse(GeographicSimplicity.isSimple(linestring(WGS84, g(0, 80), g(0, 90), g(90, 80), g(180, 80),
                g(45, 90))));
        // lines that meet in endpoints, also at the antimeridian
        assertTrue(GeographicSimplicity.isSimple(multilinestring(linestring(WGS84, g(170, 0), g(180, 0)),
                linestring(WGS84, g(-180, 0), g(-170, 0)))));
        assertFalse(GeographicSimplicity.isSimple(multilinestring(linestring(WGS84, g(170, 0), g(180, 0)),
                linestring(WGS84, g(175, 0), g(-170, 0)))));
        assertFalse(GeographicSimplicity.isSimple(multipoint(point(WGS84, g(0, 90)), point(WGS84, g(10, 90)))));
        assertTrue(GeographicSimplicity.isSimple(multipoint(point(WGS84, g(0, 89)), point(WGS84, g(10, 89)))));
        assertTrue(GeographicSimplicity.isSimple(polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 0)))));
        assertTrue(GeographicSimplicity.isSimple(new LineString<G2D>(WGS84)));
    }

    @Test
    public void boundary() {
        Geometry<G2D> b = GeographicBoundary.of(linestring(WGS84, g(0, 0), g(10, 0), g(20, 0)));
        assertEquals(multipoint(point(WGS84, g(0, 0)), point(WGS84, g(20, 0))), b);
        // a closed line, through -180 and 180
        assertTrue(GeographicBoundary.of(linestring(WGS84, g(180, 0), g(-170, 0), g(-170, 10), g(-180, 0)))
                .isEmpty());
        // two lines that meet at the pole: the pole is not on the boundary
        Geometry<G2D> poles = GeographicBoundary.of(multilinestring(linestring(WGS84, g(0, 80), g(0, 90)),
                linestring(WGS84, g(90, 90), g(90, 80))));
        assertEquals(multipoint(point(WGS84, g(0, 80)), point(WGS84, g(90, 80))), poles);
        Polygon<G2D> square = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)));
        assertEquals(linestring(WGS84, g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)), GeographicBoundary.of(square));
        assertTrue(GeographicBoundary.of(point(WGS84, g(1, 1))).isEmpty());
    }

    @Test
    public void postGisOrientation() {
        LinearRingToken<G2D> ccw = ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0));
        LinearRingToken<G2D> cw = ring(g(0, 0), g(0, 10), g(10, 10), g(10, 0), g(0, 0));
        LinearRingToken<G2D> holeCw = ring(g(2, 2), g(2, 8), g(8, 8), g(8, 2), g(2, 2));
        LinearRingToken<G2D> holeCcw = ring(g(2, 2), g(8, 2), g(8, 8), g(2, 8), g(2, 2));
        Polygon<G2D> oriented = polygon(WGS84, ccw, holeCw);
        assertSame(oriented, PostGisOrientation.apply(oriented));
        assertEquals(oriented, PostGisOrientation.apply(polygon(WGS84, cw, holeCcw)));
        assertEquals(polygon(WGS84, ccw), PostGisOrientation.apply(polygon(WGS84, cw)));
        MultiPolygon<G2D> multi = multipolygon(polygon(WGS84, cw), polygon(WGS84,
                ring(g(20, 0), g(30, 0), g(30, 10), g(20, 10), g(20, 0))));
        MultiPolygon<G2D> result = PostGisOrientation.apply(multi);
        assertEquals(polygon(WGS84, ccw), result.getGeometryN(0));
        assertSame(multi.getGeometryN(1), result.getGeometryN(1));
        assertTrue(GeographicValidity.isValid(result));
        // a ring around the pole, at latitude 60: the cap is the smaller region
        Polygon<G2D> cap = polygon(WGS84, ring(g(0, 60), g(-90, 60), g(180, 60), g(90, 60), g(0, 60)));
        Polygon<G2D> fixed = PostGisOrientation.apply(cap);
        assertTrue(GeographicRelate.within(point(WGS84, g(0, 90)), fixed));
        assertTrue(GeographicRelate.disjoint(point(WGS84, g(0, 90)), cap));
        Point<G2D> p = point(WGS84, g(1, 1));
        assertSame(p, PostGisOrientation.apply(p));
    }
}
