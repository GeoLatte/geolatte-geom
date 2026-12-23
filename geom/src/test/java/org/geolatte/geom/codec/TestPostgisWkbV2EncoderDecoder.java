package org.geolatte.geom.codec;

import org.geolatte.geom.ByteBuffer;
import org.geolatte.geom.G2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.Point;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.geolatte.geom.crs.Units;
import org.geolatte.geom.codec.testcases.PostgisTestCases;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class TestPostgisWkbV2EncoderDecoder extends TestPostgisWkbEncoderDecoder{

    @Test
    public void test_empty_point() {
        Geometry<G2D> g = new Point<G2D>(CoordinateReferenceSystems.mkGeographic(Units.DEGREE));
        ByteBuffer buf = Wkb.newEncoder(Wkb.Dialect.POSTGIS_EWKB_2).encode(g);
        ByteBuffer byteBuffer = testcases.getWKB(PostgisTestCases.EMPTY_POINT_USING_NAN);
        Geometry<?> geom = decode(byteBuffer);
        assertTrue(geom.isEmpty());
        testEncoding(byteBuffer, geom);
    }

    @Override
    protected WkbEncoder encoder() {
        return new PostgisWkbV2Encoder();
    }

    @Override
    protected WkbDecoder decoder() {
        return new PostgisWkbDecoder();
    }
}
