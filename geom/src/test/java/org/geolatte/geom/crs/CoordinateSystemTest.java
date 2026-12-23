package org.geolatte.geom.crs;

import org.geolatte.geom.G2D;
import org.geolatte.geom.M;
import org.geolatte.geom.V;
import org.junit.Test;

import static org.junit.Assert.*;

public class CoordinateSystemTest {

    @Test
    public void latitudeFirstSystemResolvesAxesInStoredOrder() {
        var latitude = CoordinateSystemAxes.LATITUDE;
        var longitude = CoordinateSystemAxes.LONGITUDE;
        var cs = new EllipsoidalCoordinateSystem2D(latitude, longitude);
        var position = new G2D(5, 50);
        assertEquals(0, cs.getAxisIndex(latitude));
        assertEquals(50, position.getCoordinate(cs.getComponentIndex(latitude)), 0);
        assertEquals(5, position.getCoordinate(cs.getComponentIndex(CoordinateSystemAxes.LONGITUDE)), 0);
        var alias = new GeodeticLongitudeCSAxis("Lon", Units.DEGREE);
        assertNotEquals(cs, new EllipsoidalCoordinateSystem2D(latitude, alias));
        assertEquals(1, cs.getAxisIndex(alias));
        assertEquals(0, cs.getComponentIndex(alias));
        var radians = new GeodeticLongitudeCSAxis("Lon", Units.RADIAN);
        assertEquals(-1, cs.getAxisIndex(radians));
        assertThrows(IllegalArgumentException.class, () -> cs.getComponentIndex(radians));
        assertComponentOrder(cs, longitude, latitude);
        assertThrows(IllegalArgumentException.class, () -> cs.getComponentIndex(CoordinateSystemAxes.X));
    }

    @Test
    public void onlyPresentAxesCountTowardsComponentIndex() {
        var x = CoordinateSystemAxes.X;
        var y = CoordinateSystemAxes.Y;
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
        var cs = new CartesianCoordinateSystem2D(second, first);
        assertComponentOrder(cs, first, second);
        var aliasX = new StraightLineAxis("alias", CoordinateSystemAxisDirection.NORTH, 0, Units.METER);
        var aliasY = new StraightLineAxis("alias", CoordinateSystemAxisDirection.NORTH, 1, Units.METER);
        assertEquals(0, cs.getComponentIndex(aliasX));
        assertEquals(1, cs.getComponentIndex(aliasY));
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
