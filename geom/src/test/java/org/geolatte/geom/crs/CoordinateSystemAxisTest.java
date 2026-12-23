package org.geolatte.geom.crs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class CoordinateSystemAxisTest {

    @Test
    public void explicitNormalOrderContributesToEqualityAndHashCode() {
        var first = new StraightLineAxis("axis", CoordinateSystemAxisDirection.NORTH, 0, Units.METER);
        var second = new StraightLineAxis("axis", CoordinateSystemAxisDirection.NORTH, 1, Units.METER);

        assertNotEquals(first, second);
        assertNotEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void axisDefinitionEqualityIncludesTheName() {
        var longitude = CoordinateSystemAxes.LONGITUDE;
        var copy = new GeodeticLongitudeCSAxis("Longitude", Units.DEGREE);
        var alias = new GeodeticLongitudeCSAxis("Lon", Units.DEGREE);

        assertEquals(longitude, copy);
        assertEquals(longitude.hashCode(), copy.hashCode());
        assertNotEquals(longitude, alias);
    }
}
