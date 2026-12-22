package org.geolatte.geom.codec;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CrsRegistry;
import org.geolatte.geom.jts.JTS;
import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;

import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class CoordinateCodecContractTest {

    @Test
    public void emptyPointUsesTheRepresentationOfItsDialect() {
        var empty = new Point<>(WGS84);
        var member = new Point<>(new G2D(10, 20), WGS84);
        var multi = new MultiPoint<>(empty, member);
        for (var dialect : Wkb.Dialect.values()) {
            var decoder = Wkb.newDecoder(dialect);
            var result = decoder.decode(Wkb.toWkb(empty, dialect), WGS84);
            var type = switch (dialect) {
                case MYSQL_WKB, POSTGIS_EWKB_1 -> GeometryType.GEOMETRYCOLLECTION;
                case HANA_EWKB -> GeometryType.MULTIPOINT;
                default -> GeometryType.POINT;
            };
            assertEquals(dialect.name(), type, result.getGeometryType());
            assertTrue(result.isEmpty());
            assertEquals(dialect.name(), multi, decoder.decode(Wkb.toWkb(multi, dialect), WGS84));
        }
    }

    @Test
    public void onlyAnEntirelyNaNPointTupleCanRepresentAnEmptyPoint() {
        double nan = Double.NaN;
        var decoder = Wkb.newDecoder(Wkb.Dialect.SFA_1_2_1);
        assertTrue(decoder.decode(tuple(1001, nan, nan, nan)).isEmpty());
        assertThrows(WkbDecodeException.class, () -> decoder.decode(tuple(1001, nan, nan, 7)));
        assertThrows(WkbDecodeException.class, () -> decoder.decode(tuple(1, nan, 2)));
        assertThrows(WkbDecodeException.class, () -> decoder.decode(tuple(1, 2, nan)));
        assertThrows(WkbDecodeException.class, () -> decoder.decode(tuple(2, 0, 0, nan, nan)));
        assertThrows(WkbDecodeException.class, () -> Wkb.fromWkb(tuple(1, nan, nan), Wkb.Dialect.POSTGIS_EWKB_1));
        assertArrayEquals(new double[]{1, 2, nan},
                decoder.decode(tuple(1001, 1, 2, nan)).getPositionN(0).toArray(null), 0);
    }

    private static ByteBuffer tuple(int type, double... coordinates) {
        boolean line = type == 2;
        var bytes = ByteBuffer.allocate(5 + (line ? 4 : 0) + coordinates.length * Double.BYTES);
        bytes.setByteOrder(ByteOrder.NDR);
        bytes.put((byte) 1);
        bytes.putInt(type);
        if (line) bytes.putInt(coordinates.length / 2);
        for (double coordinate : coordinates) bytes.putDouble(coordinate);
        return bytes;
    }

    @Test
    public void codecsConstructCoordinatesInTheGeographicCrsUnits() {
        var crs = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var expected = new Point<>(Positions.mkPosition(crs, -100, 99), crs);
        assertEquals(expected, Wkt.fromWkt("SRID=4807;POINT(300 99)"));
        assertEquals(expected, Wkt.fromWkt("POINT(300 99)", crs, Wkt.Dialect.DB2_WKT));
        assertEquals(expected, Wkb.newDecoder().decode(tuple(1, 300, 99), crs));
        assertEquals(expected, org.geolatte.geom.codec.db.sqlserver.Decoders.decode(
                org.geolatte.geom.codec.db.sqlserver.Encoders.encode(expected)));
        assertEquals(expected, org.geolatte.geom.codec.db.oracle.Decoders.decode(
                org.geolatte.geom.codec.db.oracle.Encoders.encode(expected)));
    }

    @Test
    public void emptyEnvelopesRoundTripThroughJts() {
        var empty = new Envelope<>(WGS84);
        var jts = JTS.to(empty);
        assertTrue(jts.isNull());
        assertTrue(JTS.from(jts).isEmpty());
        assertEquals(empty, JTS.from(jts, WGS84));
    }

    @Test
    public void jtsValidatesBothViewsAndOrdinarySequencesInTheTargetCrs() {
        var crs = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var point = new Point<>(Positions.mkPosition(crs, 199, 99), crs);
        var view = JTS.to(point);
        assertEquals(point, JTS.from(view, crs));
        assertThrows(IllegalArgumentException.class, () -> JTS.from(view, WGS84));
        view.getCoordinateSequence().setOrdinate(0, 0, 300);
        assertEquals(-100, JTS.from(view, crs).getPosition().getLon(), 0);
        assertEquals(199, point.getPosition().getLon(), 0);

        var factory = new GeometryFactory();
        var raw = factory.createPoint(new Coordinate(300, 99));
        assertEquals(-100, JTS.from(raw, crs).getPosition().getLon(), 0);
        var mixedZ = factory.createLineString(new Coordinate[]{new Coordinate(0, 0), new Coordinate(1, 1, 25)});
        var line = JTS.from(mixedZ);
        assertTrue(line.hasZ());
        assertTrue(Double.isNaN(line.getPositionN(0).getCoordinate(2)));
        assertEquals(25, line.getPositionN(1).getCoordinate(2), 0);
    }
}
