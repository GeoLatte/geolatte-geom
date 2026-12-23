package org.geolatte.geom.codec.db.db2;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.util.List;

import org.geolatte.geom.G2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.GeometryType;
import org.geolatte.geom.Point;
import org.geolatte.geom.codec.WktDecodeException;
import org.geolatte.geom.codec.db.Decoder;
import org.geolatte.geom.codec.db.Encoder;
import org.junit.Test;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Created by Karel Maesen, Geovise BVBA on 14/02/2018.
 */
public class Db2ClobEncoderDecoderTest {

    private final Encoder<String> encoder = new Db2ClobEncoder();
    private final Point<G2D> point = point(WGS84, g(20.345, 10.234));

    @Test
    public void acceptsAndEncodesPoint() {
        assertTrue(encoder.accepts(point));
        assertEquals("SRID=4326;POINT(20.345 10.234)", encoder.encode(point));
    }

    @Test
    public void acceptsEmptyPointsAndLinearRingsInCollections() {
        var ring = ring(WGS84, g(0, 0), g(0, 1), g(1, 0), g(0, 0));
        var collection = geometrycollection(point(WGS84), ring);
        assertTrue(encoder.accepts(collection));
        assertEquals("SRID=4326;GEOMETRYCOLLECTION(POINT EMPTY,LINESTRING(0 0,0 1,1 0,0 0))",
                encoder.encode(collection));
    }

    @Test
    public void acceptsAndEncodesEmptyGeometries() {
        for (Geometry<G2D> empty : List.of(point(WGS84), linestring(WGS84), polygon(WGS84),
                multipoint(WGS84), multilinestring(WGS84), multipolygon(WGS84), geometrycollection(WGS84))) {
            assertTrue(empty.getGeometryType().name(), encoder.accepts(empty));
            assertEquals("SRID=4326;" + empty.getGeometryType().name() + " EMPTY", encoder.encode(empty));
        }
    }

    @Test
    public void rejectsNullAndPointsThatClaimToBeCollections() {
        var misreportedPoint = new Point<>(point.getPosition(), WGS84) {
            @Override
            public GeometryType getGeometryType() {
                return GeometryType.GEOMETRYCOLLECTION;
            }
        };
        assertFalse(encoder.accepts(null));
        assertFalse(encoder.accepts(misreportedPoint));
        assertFalse(encoder.accepts(geometrycollection(point, misreportedPoint)));
    }

    @Test
    public void explicitSridTakesPrecedenceOverConfiguredSrid() {
        Decoder<Clob> decoder = new Db2ClobDecoder(3857);
        assertEquals(point, decoder.decode(new TestClob("SRID=4326;POINT(20.345 10.234)")));
        assertEquals(point, decoder.decode(new TestClob("  sRiD=4326;POINT(20.345 10.234)")));
    }

    @Test
    public void suppliesConfiguredSridForPlainWkt() {
        Decoder<Clob> decoder = new Db2ClobDecoder(4326);
        assertEquals(point, decoder.decode(new TestClob("POINT(20.345 10.234)")));
    }

    @Test
    public void shortClobsProduceWktDecodeErrors() {
        Decoder<Clob> decoder = new Db2ClobDecoder(4326);
        for (String text : List.of("", "S", "SR", "SRI", "SRID")) {
            assertThrows("CLOB text '" + text + "'", WktDecodeException.class,
                    () -> decoder.decode(new TestClob(text)));
        }
    }

    private static final class TestClob implements Clob {

        private final String value;

        TestClob(String value) {
            this.value = value;
        }

        @Override
        public long length() {
            return value.length();
        }

        @Override
        public String getSubString(long pos, int length) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Reader getCharacterStream() {
            throw new UnsupportedOperationException();
        }

        @Override
        public InputStream getAsciiStream() {
            return new ByteArrayInputStream(value.getBytes(StandardCharsets.US_ASCII));
        }

        @Override
        public long position(String searchstr, long start) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long position(Clob searchstr, long start) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int setString(long pos, String str) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int setString(long pos, String str, int offset, int len) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OutputStream setAsciiStream(long pos) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Writer setCharacterStream(long pos) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void truncate(long len) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void free() {
            // This in-memory fixture owns no external resources.
        }

        @Override
        public Reader getCharacterStream(long pos, long length) {
            throw new UnsupportedOperationException();
        }
    }
}
