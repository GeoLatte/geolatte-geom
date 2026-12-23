package org.geolatte.geom;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/**
 * The contract of positions that store their ordinates in fields.
 */
public class PositionStorageTest {

    @Test
    public void everyLayoutReturnsItsOrdinatesInNormalOrder() {
        for (PositionType type : PositionType.values()) {
            double[] ordinates = Arrays.copyOf(new double[]{10, 20, 30, 40}, type.getFactory().getCoordinateDimension());
            Position position = type.read(ordinates, 0);
            assertFalse(position.isEmpty());
            assertArrayEquals(ordinates, position.toArray(null), 0);
            for (int i = 0; i < ordinates.length; i++) {
                assertEquals(ordinates[i], position.getCoordinate(i), 0);
            }
            assertEquals(Arrays.toString(ordinates), position.toString());
        }
    }

    @Test
    public void layoutsReadAtAnOffset() {
        double[] packed = {1, 2, 3, 4, 5, 6, 7, 8};
        assertEquals(new C3DM(5, 6, 7, 8), PositionType.C3DM.read(packed, 4));
        assertEquals(new G2DM(4, 5, 6), PositionType.G2DM.read(packed, 3));
    }

    @Test
    public void emptyPositionsHaveNoOrdinates() {
        Position[] empties = {new C2D(), new C2DM(), new C3D(), new C3DM(), new G2D(), new G2DM(), new G3D(),
                new G3DM(), new M(), new V()};
        for (Position empty : empties) {
            assertTrue(empty.isEmpty());
            assertEquals(0, empty.toArray(null).length);
            assertEquals("[]", empty.toString());
            for (int i = -1; i < 5; i++) {
                assertTrue(Double.isNaN(empty.getCoordinate(i)));
            }
            assertEquals(empty, PositionStorageTest.emptyOf(empty));
            assertEquals(empty.hashCode(), PositionStorageTest.emptyOf(empty).hashCode());
        }
        assertNotEquals(new C2D(), new G2D());
        assertNotEquals(new M(), new V());
    }

    @Test
    public void anIndexOutsideTheDimensionOfANonEmptyPositionIsRejected() {
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> new C2D(1, 2).getCoordinate(2));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> new C2D(1, 2).getCoordinate(-1));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> new C3D(1, 2, 3).getCoordinate(3));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> new G3DM(1, 2, 3, 4).getCoordinate(4));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> new M(1).getCoordinate(1));
    }

    @Test
    public void aMissingOptionalOrdinateDoesNotMakeAPositionEmpty() {
        C3D position = new C3D(1, 2, Double.NaN);
        assertFalse(position.isEmpty());
        assertEquals(1, position.getX(), 0);
        assertTrue(Double.isNaN(position.getZ()));
        assertEquals(position, new C3D(1, 2, Double.NaN));
        assertEquals(position.hashCode(), new C3D(1, 2, Double.NaN).hashCode());
        assertFalse(new M(Double.NaN).isEmpty());
        assertNotEquals(new M(Double.NaN), new M());
    }

    @Test
    public void equalityIsExactPerOrdinate() {
        assertNotEquals(new C2D(0.0, 1), new C2D(-0.0, 1));
        assertNotEquals(new C3D(1, 2, 3), new C3D(1, 2, 4));
        assertNotEquals(new C2DM(1, 2, 3), new C3D(1, 2, 3));
        assertEquals(new G3DM(1, 2, 3, 4).hashCode(), new G3DM(1, 2, 3, 4).hashCode());
    }

    @Test
    public void horizontalOrdinatesMustBeFinite() {
        assertThrows(IllegalArgumentException.class, () -> new C2D(Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> new C3D(1, Double.POSITIVE_INFINITY, 0));
        assertThrows(IllegalArgumentException.class, () -> new G2D(Double.NaN, 1));
    }

    private static Position emptyOf(Position position) {
        if (position instanceof M) return new M();
        if (position instanceof V) return new V();
        return PositionType.forClass(position.getClass()).getFactory().mkPosition();
    }
}
