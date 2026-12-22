package org.geolatte.geom.codec.db.oracle;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.junit.Rule;
import org.junit.Test;

import static org.geolatte.geom.CrsMock.*;
import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.codec.db.oracle.SDOGeometryHelper.sdoGeometry;
import static org.junit.Assert.assertEquals;

/**
 * Created by Karel Maesen, Geovise BVBA on 01/04/15.
 */
public class TestPointSdoEncoder {

    @Rule
    public final SdoPointSettingRule sdoPointSetting = new SdoPointSettingRule();


    @Test
    public void test2DMPointNullCrs() {
        Point<C2DM> point = point(CoordinateReferenceSystems.PROJECTED_2DM_METER, cM(12, 14, 3));
        SDOGeometry expected = sdoGeometry(3301, -1, null, new int[]{1, 1, 1}, new Double[]{12d, 14d, 3d});
        assertEquals(expected, Encoders.encode(point));
    }


    @Test
    public void test3DPointWGS() {
        Point<G3D> point = point(WGS84_Z, g(12, 14, 3));
        SDOGeometry expected = sdoGeometry(3001, 4326, null, new int[]{1, 1, 1}, new Double[]{12d, 14d, 3d});
        assertEquals(expected, Encoders.encode(point));
    }

    @Test
    public void test3DMPointWGS() {
        Point<G3DM> point = point(WGS84_ZM, g(12, 14, 3, 6));
        SDOGeometry expected = sdoGeometry(4401, 4326, null, new int[]{1, 1, 1}, new Double[]{12d, 14d, 3d, 6d});
        assertEquals(expected, Encoders.encode(point));
    }

    @Test
    public void testPointEncoding3D() {
        Point<G3D> point = point(WGS84_Z, g(12, 14, 3));
        sdoPointSetting.set("true");
        SDOGeometry expected = sdoGeometry(3001, 4326, new SDOPoint(12d, 14d, 3d), null, null);
        assertEquals(expected, Encoders.encode(point));
    }

    @Test
    public void testPointEncoding2D() {
        Point<G2D> point = point(WGS84, g(12, 14));
        sdoPointSetting.set("true");
        SDOGeometry expected = sdoGeometry(2001, 4326, new SDOPoint(12d, 14d), null, null);
        assertEquals(expected, Encoders.encode(point));
    }

    @Test
    public void testPointEncoding4DIgnoresUseSDOPointFeature() {
        Point<G3DM> point = point(WGS84_ZM, g(12, 14, 3d, 6d));
        sdoPointSetting.set("true");
        SDOGeometry expected = sdoGeometry(4401, 4326, null, new int[]{1, 1, 1}, new Double[]{12d, 14d, 3d, 6d});
        assertEquals(expected, Encoders.encode(point));
    }

}
