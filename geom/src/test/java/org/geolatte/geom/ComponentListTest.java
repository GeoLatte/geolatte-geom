package org.geolatte.geom;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_2D_METER;
import static org.junit.Assert.*;

/**
 * Polygons and geometry collections are built from lists and return their components as unmodifiable lists.
 */
public class ComponentListTest {

    private final LinearRing<C2D> shell = ring(PROJECTED_2D_METER, c(0, 0), c(10, 0), c(10, 10), c(0, 10), c(0, 0));
    private final LinearRing<C2D> hole = ring(PROJECTED_2D_METER, c(2, 2), c(2, 4), c(4, 4), c(4, 2), c(2, 2));
    private final Point<C2D> first = point(PROJECTED_2D_METER, c(1, 1));
    private final Point<C2D> second = point(PROJECTED_2D_METER, c(2, 2));

    @Test
    public void polygonFromAListEqualsPolygonFromRings() {
        Polygon<C2D> polygon = new Polygon<>(List.of(shell, hole));
        assertEquals(new Polygon<>(shell, hole), polygon);
        assertSame(shell, polygon.getExteriorRing());
        assertSame(hole, polygon.getInteriorRingN(0));
        assertEquals(List.of(shell, hole), polygon.components());
    }

    @Test
    public void polygonRejectsAnEmptyOrInvalidList() {
        assertThrows(IllegalArgumentException.class, () -> new Polygon<C2D>(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Polygon<C2D>((List<LinearRing<C2D>>) null));
        assertThrows(IllegalArgumentException.class, () -> new Polygon<>(Arrays.asList(shell, null)));
        assertThrows(IllegalArgumentException.class,
                () -> new Polygon<>(List.of(shell, new LinearRing<>(PROJECTED_2D_METER))));
    }

    @Test
    public void collectionsFromAListEqualCollectionsFromMembers() {
        assertEquals(new MultiPoint<>(first, second), new MultiPoint<>(List.of(first, second)));
        assertEquals(new GeometryCollection<>(first, new Polygon<>(shell)),
                new GeometryCollection<>(List.of(first, new Polygon<>(shell))));
        assertEquals(new MultiPolygon<>(new Polygon<>(shell)), new MultiPolygon<>(List.of(new Polygon<>(shell))));
        LineString<C2D> line = linestring(PROJECTED_2D_METER, c(0, 0), c(1, 1));
        assertEquals(new MultiLineString<>(line), new MultiLineString<>(List.of(line)));
    }

    @Test
    public void collectionsRejectAnEmptyListOrANullMember() {
        assertThrows(IllegalArgumentException.class, () -> new MultiPoint<C2D>(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new MultiPoint<C2D>((List<Point<C2D>>) null));
        assertThrows(IllegalStateException.class, () -> new MultiPoint<>(Arrays.asList(first, null)));
    }

    @Test
    public void componentsAreUnmodifiableAndIndependentOfTheSource() {
        List<Point<C2D>> source = new ArrayList<>(List.of(first, second));
        MultiPoint<C2D> points = new MultiPoint<>(source);
        source.clear();
        assertEquals(List.of(first, second), points.components());
        assertEquals(2, points.getNumGeometries());
        assertThrows(UnsupportedOperationException.class, () -> points.components().add(first));
        assertThrows(UnsupportedOperationException.class, () -> points.iterator().remove());

        List<LinearRing<C2D>> rings = new ArrayList<>(List.of(shell, hole));
        Polygon<C2D> polygon = new Polygon<>(rings);
        rings.clear();
        assertEquals(2, polygon.getNumGeometries());
        assertThrows(UnsupportedOperationException.class, () -> polygon.components().remove(0));
    }

    @Test
    public void emptyGeometriesHaveNoComponents() {
        assertTrue(new Polygon<>(PROJECTED_2D_METER).components().isEmpty());
        assertTrue(new GeometryCollection<>(PROJECTED_2D_METER).components().isEmpty());
    }
}
