package org.geolatte.geom;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_2D_METER;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_3D_METER;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

/**
 * Created by Karel Maesen, Geovise BVBA on 06/02/16.
 */
public class NestedPositionSequenceTest {

    @Test
    public void coordinateTraversalVisitsPackedAndNestedTuplesInOrder() {
        var crs = PROJECTED_3D_METER;
        var line = linestring(crs, c(1, 2, Double.NaN), c(-0.0, 3, 4));
        var empty = point(crs);
        var nested = geometrycollection(empty, geometrycollection(line), empty);
        for (var sequence : List.of(line.getPositions(), nested.getPositions())) {
            var tuples = new ArrayList<double[]>();
            sequence.forEachCoordinates(tuple -> tuples.add(tuple.clone()));
            assertEquals(2, tuples.size());
            assertArrayEquals(new double[]{1, 2, Double.NaN}, tuples.get(0), 0);
            assertArrayEquals(new double[]{-0.0, 3, 4}, tuples.get(1), 0);
        }
    }

    @Test
    public void emptyCoordinateTraversalSkipsTheActionAndRejectsNull() {
        for (var sequence : List.of(point(WGS84).getPositions(), Geometry.<G2D>nestPositionSequences(null))) {
            sequence.forEachCoordinates(tuple -> fail("Unexpected coordinate tuple"));
            assertThrows(NullPointerException.class, () -> sequence.forEachCoordinates(null));
        }
    }

    @Test
    public void nextTraversesChildBoundariesWithoutCallingHasNext() {
        var empty = point(WGS84);
        var first = point(WGS84, g(1, 2));
        var second = point(WGS84, g(3, 4));
        var collection = geometrycollection(empty, first, empty, geometrycollection(second), empty);
        var it = collection.getPositions().iterator();

        assertEquals(first.getPosition(), it.next());
        assertEquals(second.getPosition(), it.next());
        assertThrows(NoSuchElementException.class, it::next);
        assertFalse(it.hasNext());
    }

    @Test
    public void emptyNestedIteratorsAreExhaustedFromTheStart() {
        var noChildren = Geometry.<G2D>nestPositionSequences(null);
        var emptyChildren = multipoint(point(WGS84), point(WGS84)).getPositions();
        for (var sequence : List.of(noChildren, emptyChildren)) {
            assertThrows(NoSuchElementException.class, sequence.iterator()::next);
            assertFalse(sequence.iterator().hasNext());
        }
    }

    @Test
    public void equalityIgnoresStorageAndChildBoundaries() {
        var crs = PROJECTED_3D_METER;
        var a = point(crs, c(-0.0, 2, Double.NaN));
        var b = point(crs, c(3, 4, 5));
        var line = linestring(crs, a.getPosition(), b.getPosition());
        var packed = line.getPositions();
        var nested = multipoint(a, b).getPositions();
        var repartitioned = geometrycollection(point(crs), geometrycollection(line), point(crs)).getPositions();

        assertEquals(packed, nested);
        assertEquals(nested, packed);
        assertEquals(nested, repartitioned);
        assertEquals(repartitioned, packed);
        assertEquals(packed.hashCode(), nested.hashCode());
        assertEquals(packed.hashCode(), repartitioned.hashCode());
        var keys = new HashSet<PositionSequence<C3D>>();
        keys.add(repartitioned);
        assertTrue(keys.contains(packed));
        assertNotEquals(nested, multipoint(b, a).getPositions());
        assertNotEquals(nested, a.getPositions());
        assertNotEquals(nested, linestring(crs, c(+0.0, 2, Double.NaN), b.getPosition()).getPositions());
        assertNotEquals(nested, linestring(WGS84, g(-0.0, 2), g(3, 4)).getPositions());
    }

    @Test
    public void emptySequencesRetainTheirPositionClass() {
        var packed = point(PROJECTED_2D_METER).getPositions();
        var nested = multipoint(point(PROJECTED_2D_METER), point(PROJECTED_2D_METER)).getPositions();
        assertEquals(packed, nested);
        assertEquals(nested, packed);
        assertEquals(packed.hashCode(), nested.hashCode());
        assertNotEquals(nested, point(WGS84).getPositions());
    }

    @Test
    public void testReverse() {
        PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.fixedSized(2, C2D.class);
        PositionSequence<C2D> p = builder.add(1, 0).add(2, 3).toPositionSequence();
        PositionSequenceBuilder<C2D> builder2 = PositionSequenceBuilders.fixedSized(3, C2D.class);
        PositionSequence<C2D> p2 = builder2.add(5,6).add(7,8).add(10,11).toPositionSequence();

        var nps = multilinestring(new LineString<>(p, PROJECTED_2D_METER),
                new LineString<>(p2, PROJECTED_2D_METER)).getPositions();

        PositionSequenceBuilder<C2D> builder3 = PositionSequenceBuilders.fixedSized(2, C2D.class);
        PositionSequence<C2D> rp = builder3.add(2, 3).add(1, 0).toPositionSequence();
        PositionSequenceBuilder<C2D> builder4 = PositionSequenceBuilders.fixedSized(3, C2D.class);
        PositionSequence<C2D> rp2 = builder4.add(10,11).add(7,8).add(5,6).toPositionSequence();

        var rnps = multilinestring(new LineString<>(rp2, PROJECTED_2D_METER),
                new LineString<>(rp, PROJECTED_2D_METER)).getPositions();

        assertEquals(rnps, nps.reverse());
    }
}
