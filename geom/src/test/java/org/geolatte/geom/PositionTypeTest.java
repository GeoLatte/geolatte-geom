package org.geolatte.geom;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class PositionTypeTest {
    @Test
    public void offsetReadsMatchTheTypedFactoriesForEveryLayout() {
        for (PositionType type : PositionType.values()) {
            var factory = type.getFactory();
            var data = new double[]{99, 1, 2, 3, 4};
            var expected = Positions.mkPosition(factory.forClass(), 1, 2, 3, 4);
            var position = type.read(data, 1);
            assertEquals(expected, position);
            int dimension = position.getCoordinateDimension();
            assertArrayEquals(Arrays.copyOfRange(data, 1, 1 + dimension), position.toArray(null), 0);
            assertEquals(dimension, factory.getCoordinateDimension());
            assertEquals(position instanceof C3D || position instanceof G3D, factory.hasZComponent());
            assertEquals(position instanceof Measured, factory.hasMComponent());
            assertEquals(position instanceof Measured ? dimension - 1 : -1, factory.getMComponentIndex());
            assertSame(type, PositionType.forClass(position.getClass()));
            data[1] = -1;
            assertEquals(1, position.getCoordinate(0), 0);
            assertThrows(IndexOutOfBoundsException.class, () -> type.read(data, -1));
            assertThrows(IndexOutOfBoundsException.class,
                    () -> type.read(data, data.length - factory.getCoordinateDimension() + 1));
            assertTrue(factory.mkPosition().isEmpty());
        }
    }

    @Test
    public void lookupIsRestrictedToTheBuiltInClassTokens() {
        class ExtendedC2D extends C2D {}
        assertThrows(UnsupportedOperationException.class, () -> Positions.getFactoryFor(ExtendedC2D.class));
        assertSame(PositionType.C2D.getFactory(), Positions.getFactoryFor(C2D.class));
    }

    @Test
    public void classBasedCartesian3DFactoryRetainsItsDefaultHeight() {
        assertEquals(new C3D(1, 2, 0), Positions.mkPosition(C3D.class, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> Positions.mkPosition(G3D.class, 1, 2));
    }
}
