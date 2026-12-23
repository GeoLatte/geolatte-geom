package org.geolatte.geom;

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
        assertNotEquals( new C2DM( 1, 2, 4), position );
    }
}
