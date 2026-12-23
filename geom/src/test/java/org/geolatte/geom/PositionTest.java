package org.geolatte.geom;

import org.geolatte.geom.crs.*;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Created by maesenka on 12/08/14.
 */
public class PositionTest {

    @Test
    public void emptyPositionReusesAnEmptyArray() {
        var position = new C2D();
        double[] empty = new double[0];
        assertSame(empty, position.toArray(empty));

        double[] buffer = {7, 8};
        double[] result = position.toArray(buffer);
        assertEquals(0, result.length);
        assertSame(result, position.toArray(null));
        assertArrayEquals(new double[]{7, 8}, buffer, 0.0);
    }

    @Test
    public void nonEmptyPositionCopiesOnlyItsCoordinates() {
        var position = new C2D(1, 2);
        double[] buffer = {7, 8, 9};
        assertSame(buffer, position.toArray(buffer));
        assertArrayEquals(new double[]{1, 2, 9}, buffer, 0.0);
        assertArrayEquals(new double[]{1, 2}, position.toArray(new double[1]), 0.0);
    }

    @Test
    public void cartesianAndGeographicPositionsAreDistinct() {
        var cartesian = new C2D(1, 2);
        var geographic = new G2D(1, 2);
        assertNotEquals(cartesian, geographic);
        assertNotEquals(geographic, cartesian);
    }

    @Test
    public void measureAndElevationAreDistinct() {
        var measured = new C2DM(1, 2, 3);
        var elevated = new C3D(1, 2, 3);
        assertNotEquals(measured, elevated);
        assertNotEquals(elevated, measured);
    }

    @Test
    public void sameClassEqualityUsesEveryCoordinate() {
        var position = new C2DM(1, 2, 3);
        var copy = new C2DM(1, 2, 3);
        assertEquals(position, copy);
        assertEquals(position.hashCode(), copy.hashCode());
        assertNotEquals(position, new C2DM(1, 2, 4));
    }

    @Test
    public void latitudeFirstSystemResolvesAxesInStoredOrder() {
        var latitude = CoordinateSystemAxis.mkLatAxis();
        var longitude = CoordinateSystemAxis.mkLonAxis();
        var cs = new EllipsoidalCoordinateSystem2D(latitude, longitude);
        var position = new G2D(5, 50);
        assertEquals(0, cs.getAxisIndex(latitude));
        assertEquals(50, position.getCoordinate(cs.getComponentIndex(latitude)), 0);
        assertEquals(5, position.getCoordinate(cs.getComponentIndex(CoordinateSystemAxis.mkLonAxis())), 0);
        assertComponentOrder(cs, longitude, latitude);
        assertThrows(IllegalArgumentException.class, () -> cs.getComponentIndex(CoordinateSystemAxis.mkXAxis()));
    }

    @Test
    public void onlyPresentAxesCountTowardsComponentIndex() {
        var x = CoordinateSystemAxis.mkXAxis();
        var y = CoordinateSystemAxis.mkYAxis();
        var z = new VerticalStraightLineAxis("Z", Units.METER);
        var m = new MeasureStraightLineAxis("M", Units.METER);
        assertComponentOrder(new CartesianCoordinateSystem2DM(x, y, m), x, y, m);
        assertComponentOrder(new CartesianCoordinateSystem3DM(x, y, z, m), x, y, z, m);
        assertComponentOrder(new OneDimensionCoordinateSystem<>(m, M.class), m);
        assertComponentOrder(new OneDimensionCoordinateSystem<>(z, V.class), z);
    }

    @Test
    public void explicitAxisOrderOverridesDirectionDefault() {
        var first = new StraightLineAxis("first", CoordinateSystemAxisDirection.NORTH, 0, Units.METER);
        var second = new StraightLineAxis("second", CoordinateSystemAxisDirection.NORTH, 1, Units.METER);
        assertComponentOrder(new CartesianCoordinateSystem2D(second, first), first, second);
    }

    private static void assertComponentOrder(CoordinateSystem<?> cs, CoordinateSystemAxis... expected) {
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], cs.getAxisForComponentIndex(i));
            assertEquals(i, cs.getComponentIndex(expected[i]));
        }
        assertThrows(IndexOutOfBoundsException.class, () -> cs.getAxisForComponentIndex(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> cs.getAxisForComponentIndex(expected.length));
    }
}
