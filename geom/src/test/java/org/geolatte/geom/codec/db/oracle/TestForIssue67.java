package org.geolatte.geom.codec.db.oracle;

import org.junit.Rule;
import org.junit.Test;

import static org.geolatte.geom.builder.DSL.g;
import static org.geolatte.geom.builder.DSL.point;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.assertEquals;

/**
 * Created by Karel Maesen, Geovise BVBA on 01/08/2018.
 */
public class TestForIssue67 {

    @Rule
    public final SdoPointSettingRule sdoPointSetting = new SdoPointSettingRule();

    @Test
    public void encodesFractionalWgs84CoordinatesAsAnSdoPoint() {
        sdoPointSetting.set("true");
        var point = point(WGS84, g(4.96, 53.56));
        var expected = new SDOGeometry(SDOGType.parse(2001), 4326, new SDOPoint(4.96, 53.56), null, null);
        assertEquals(expected, Encoders.encode(point));
    }
}
