package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.*;
import static org.junit.Assert.*;

import org.geolatte.geom.crs.LinearUnit;
import org.junit.Test;

/**
 * Created by Karel Maesen, Geovise BVBA on 02/06/2020.
 */
public class BoxTest {

    CoordinateReferenceSystem<G3D> WGS = addVerticalSystem(WGS84, G3D.class, LinearUnit.METER);
    CoordinateReferenceSystem<C2DM> PRM = PROJECTED_2DM_METER;

    @Test
    public void checkEmpty(){
        Box<G3D> box = Box.mkEmpty(WGS);
        Box<G3D> box2 = Box.mkEmpty(WGS);
        assertTrue(box.lowerLeft().isEmpty());
        assertTrue(box.upperRight().isEmpty());
        assertEquals(box, box2);

        Box<G3D> boxNe = new Box<>(new G3D(1.0, 1.0), new G3D(10.0, 10.0), WGS);
        assertNotEquals(box, boxNe);

    }

    @Test
    public void checkUnion(){
        Box<C2DM> box1 = new Box<>(new C2DM(1.0, 1.0, 1.0), new C2DM(10.0, 10.0, 10.0), PRM);
        Box<C2DM> box2 = new Box<>(new C2DM(0.0, 5.0, 0.0), new C2DM(5.0, 20, 9.0), PRM);
        Box<C2DM> expected = new Box<>(new C2DM(0.0, 1.0, 0.0), new C2DM(10.0, 20, 10.0), PRM);

        Box<C2DM> unioned = box1.union(box2);
        assertEquals(expected, unioned);
        assertEquals(expected, box2.union(box1));
        assertTrue(unioned.contains(box1));
        assertTrue(unioned.contains(box2));
    }

    @Test
    public void intersectionWithEmptyBoxIsEmptyInEitherOrder() {
        var empty = Box.mkEmpty(PRM);
        var box = new Box<>(new C2DM(0, 0, 0), new C2DM(1, 1, 1), PRM);

        assertEquals(empty, box.intersect(empty));
        assertEquals(empty, empty.intersect(box));
        assertEquals(empty, empty.intersect(empty));
    }

    @Test
    public void intersectionRequiresMatchingCrsEvenForEmptyBoxes() {
        var empty = Box.mkEmpty(WEB_MERCATOR);
        var box = new Box<>(new C2D(0, 0), new C2D(1, 1), PROJECTED_2D_METER);

        assertThrows(IllegalArgumentException.class, () -> box.intersect(empty));
        assertThrows(IllegalArgumentException.class, () -> empty.intersect(box));
    }

    @Test
    public void emptyBoxesFollowSetContainmentAndOverlapRules() {
        var empty = Box.mkEmpty(PRM);
        var box = new Box<>(new C2DM(0, 0, 0), new C2DM(2, 2, 2), PRM);
        assertTrue(empty.within(empty));
        assertTrue(empty.within(box));
        assertTrue(box.contains(empty));
        assertFalse(box.within(empty));
        assertFalse(empty.intersects(box));
        assertFalse(box.intersects(empty));
        assertFalse(empty.intersects(empty));
        assertEquals(box, empty.union(box));
        assertEquals(box, box.union(empty));
    }

    @Test
    public void allBoxPredicatesRequireMatchingCrs() {
        var box = new Box<>(new C2D(0, 0), new C2D(1, 1), PROJECTED_2D_METER);
        var foreign = new Box<>(new C2D(0, 0), new C2D(1, 1), WEB_MERCATOR);
        var foreignEmpty = Box.mkEmpty(WEB_MERCATOR);
        assertThrows(IllegalArgumentException.class, () -> box.intersects(foreign));
        assertThrows(IllegalArgumentException.class, () -> box.intersects(foreignEmpty));
        assertThrows(IllegalArgumentException.class, () -> foreignEmpty.intersects(box));
        assertThrows(IllegalArgumentException.class, () -> box.within(foreignEmpty));
        assertThrows(IllegalArgumentException.class, () -> foreignEmpty.contains(box));
        assertThrows(IllegalArgumentException.class, () -> box.union(foreignEmpty));
    }

    @Test
    public void overlapIncludesBoundaryContactAndUsesTheMeasureAxis() {
        var box = new Box<>(new C2DM(0, 0, 0), new C2DM(2, 2, 2), PRM);
        var touching = new Box<>(new C2DM(2, 2, 2), new C2DM(3, 3, 3), PRM);
        var beyondMeasure = new Box<>(new C2DM(0, 0, 3), new C2DM(2, 2, 4), PRM);
        var sharedCorner = new Box<>(box.upperRight(), box.upperRight(), PRM);
        assertTrue(box.intersects(touching));
        assertEquals(sharedCorner, box.intersect(touching));
        assertTrue(sharedCorner.within(box));
        assertFalse(touching.within(box));
        assertFalse(box.intersects(beyondMeasure));
        assertTrue(box.intersect(beyondMeasure).isEmpty());
    }

    @Test
    public void populatedBoxesRequireOrderedBoundsOnEveryAxis() {
        var origin = new C2DM(0, 0, 0);
        var missingM = new C2DM(0, 0, Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> new Box<>(new C2DM(), origin, PRM));
        assertThrows(IllegalArgumentException.class, () -> new Box<>(origin, new C2DM(), PRM));
        assertThrows(IllegalArgumentException.class, () -> new Box<>(missingM, origin, PRM));
        assertThrows(IllegalArgumentException.class, () -> new Box<>(origin, missingM, PRM));
        assertThrows(IllegalArgumentException.class, () -> new Box<>(origin, new C2DM(1, 1, -1), PRM));
        var box = new Box<>(origin, origin, PRM);
        assertFalse(box.contains(missingM));
        assertFalse(box.contains(new C2DM()));
        assertTrue(box.contains(origin));
    }

    @Test
    public void rejectsInfiniteBoundsEvenWhenOrdered() {
        var origin = new C2DM(0, 0, 0);
        assertThrows(IllegalArgumentException.class,
                () -> new Box<>(new C2DM(Double.NEGATIVE_INFINITY, 0, 0), origin, PRM));
        assertThrows(IllegalArgumentException.class,
                () -> new Box<>(origin, new C2DM(0, 0, Double.POSITIVE_INFINITY), PRM));
        assertTrue(new Box<>(new C2DM(), new C2DM(), PRM).isEmpty());
    }

    @Test
    public void geometryBoundingBoxUsesEveryOrdinate() {
        for (double m : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            var point = new Point<>(new C2DM(1, 2, m), PRM);
            assertThrows(IllegalArgumentException.class, point::getBoundingBox);
        }
        var position = new C2DM(1, Double.MAX_VALUE, -Double.MAX_VALUE);
        assertEquals(new Box<>(position, position, PRM), new Point<>(position, PRM).getBoundingBox());
    }

    @Test
    public void checkIntersection(){
        Box<C2DM> box1 = new Box<>(new C2DM(1.0, 1.0, 1.0), new C2DM(10.0, 10.0, 10.0), PRM);
        Box<C2DM> box2 = new Box<>(new C2DM(0.0, 5.0, 0.0), new C2DM(5.0, 20, 9.0), PRM);
        Box<C2DM> expected = new Box<>(new C2DM(1.0, 5.0, 1.0), new C2DM(5.0, 10, 9.0), PRM);

        Box<C2DM> intersection = box1.intersect(box2);
        assertEquals(expected, intersection);
        assertEquals(expected, box2.intersect(box1));
        assertTrue(box1.contains(intersection));
        assertTrue(box2.contains(intersection));
    }



}
