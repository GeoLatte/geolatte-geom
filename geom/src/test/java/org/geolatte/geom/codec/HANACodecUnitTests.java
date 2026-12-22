/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2012 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.codec;

import org.geolatte.geom.*;
import org.geolatte.geom.codec.testcases.CodecUnitTestBase;
import org.geolatte.geom.codec.testcases.HANAJDBCUnitTestInputs;
import org.geolatte.geom.codec.testcases.HANAJDBCWithSRIDTestInputs;
import org.geolatte.geom.codec.testcases.WktWkbCodecTestBase;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.junit.Test;

import static org.geolatte.geom.CrsMock.WGS84_ZM;
import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.codec.Wkb.Dialect.HANA_EWKB;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_3DM_METER;
import static org.junit.Assert.assertEquals;

/**
 * @author Jonathan Bregler
 */
public class HANACodecUnitTests extends CodecUnitTestBase {

    private final HANAJDBCWithSRIDTestInputs fixturesWithSrid = new HANAJDBCWithSRIDTestInputs();
    private final WktDecoder wktDecoder = Wkt.newDecoder(Wkt.Dialect.HANA_EWKT);
    private final WktEncoder wktEncoder = Wkt.newEncoder(Wkt.Dialect.HANA_EWKT);
    private final WkbDecoder wkbDecoder = Wkb.newDecoder(HANA_EWKB);
    private final WkbEncoder wkbEncoder = Wkb.newEncoder(HANA_EWKB);
	
    @Test
    public void test_wkt_codec_without_srid() {
    	HANAJDBCUnitTestInputs testCases = new HANAJDBCUnitTestInputs();
        for (Integer testCase : testCases.getCases()) {
            String wkt = addSRID(testCases.getWKT(testCase));
            Geometry<?> geom = getWktDecoder().decode(wkt);
            assertEquals(String.format("Wkt decoder gives incorrect result for case: %d : ", testCase) + wkt, testCases.getExpected(testCase), geom);
            if (testCases.isWktEncodingCase(testCase)) {
                assertEquals("Wkt encoder gives incorrect result for case:" + wkt, wkt, getWktEncoder().encode(geom));
            }
        }
    }

    @Test
    public void test_wkb_codec_without_srid() {
    	HANAJDBCUnitTestInputs testCases = new HANAJDBCUnitTestInputs();
        for (Integer testCase : testCases.getCases()) {
            ByteBuffer wkb = addSRID(testCases.getWKB(testCase));
            Geometry<?> geom = getWkbDecoder().decode(wkb);
            wkb.rewind();
            assertEquals("WKB decoder gives incorrect result for case: " + testCase, testCases.getExpected(testCase), geom);
            assertEquals("WKB encoder gives incorrect result for case: " + testCase, wkb, getWkbEncoder().encode(geom, ByteOrder.NDR));
            assertEquals("WKB encoder gives incorrect result for case: " + testCase, wkb, getWkbEncoder().encode(testCases.getExpected(testCase), ByteOrder.NDR));
        }
    }

    @Test
	public void test_regression_no_srid(){
		ByteBuffer buf = ByteBuffer.from("01B90B002000000000000000000000F03F000000000000F03F000000000000F03F000000000000F03F");
		Geometry<?> geom = wkbDecoder.decode(buf);
		assertEquals(point(PROJECTED_3DM_METER, c(1, 1, 1, 1)), geom);
	}

	@Test
	public void test_regression_wgs84(){
		ByteBuffer buf = ByteBuffer.from("01B90B0020E6100000000000000000F03F000000000000F03F000000000000F03F000000000000F03F");
		Geometry<?> geom = wkbDecoder.decode(buf);
		assertEquals(point(WGS84_ZM, g(1, 1, 1, 1)), geom);
	}

    @Test
    public void emptyPointKeepsItsTypeInWktAndEncodesAsMultiPointInWkb() {
        var empty = Geometries.mkEmptyPoint(CoordinateReferenceSystems.WGS84);
        String wkt = "SRID=4326;POINT EMPTY";
        assertEquals(empty, wktDecoder.decode(wkt));
        assertEquals(wkt, wktEncoder.encode(empty));
        assertEquals(fixturesWithSrid.getWKB(46), wkbEncoder.encode(empty, ByteOrder.NDR));
    }

    @Test
    public void emptyPointInCollectionKeepsItsTypeInWktAndEncodesAsMultiPointInWkb() {
        var crs = CoordinateReferenceSystems.WGS84;
        var collection = geometrycollection(point(crs, g(4, 0)), point(crs), linestring(crs, g(4, 2), g(5, 3)));
        String wkt = "SRID=4326;GEOMETRYCOLLECTION(POINT(4 0),POINT EMPTY,LINESTRING(4 2,5 3))";
        assertEquals(collection, wktDecoder.decode(wkt));
        assertEquals(wkt, wktEncoder.encode(collection));
        assertEquals(fixturesWithSrid.getWKB(47), wkbEncoder.encode(collection, ByteOrder.NDR));
    }
    
    private ByteBuffer addSRID(ByteBuffer wkb) {
        byte[] bytes = wkb.toByteArray();
        byte[] withSrid = new byte[bytes.length + Integer.BYTES];
        int headerSize = 1 + Integer.BYTES;
        System.arraycopy(bytes, 0, withSrid, 0, headerSize);
        int flagIndex = bytes[0] == 1 ? 4 : 1;
        withSrid[flagIndex] |= 0x20;
        // The four zero bytes after the geometry type encode SRID 0.
        System.arraycopy(bytes, headerSize, withSrid, headerSize + Integer.BYTES, bytes.length - headerSize);
        return ByteBuffer.from(withSrid);
    }
    
    private String addSRID(String wkt) {
    	return "SRID=0;" + wkt;
    }

	@Override
	protected WktWkbCodecTestBase getTestCases() {
		return fixturesWithSrid;
	}

	@Override
	protected WktDecoder getWktDecoder() {
		return this.wktDecoder;
	}

	@Override
	protected WktEncoder getWktEncoder() {
		return this.wktEncoder;
	}

	@Override
	protected WkbDecoder getWkbDecoder() {
		return this.wkbDecoder;
	}

	@Override
	protected WkbEncoder getWkbEncoder() {
		return this.wkbEncoder;
	}
}
