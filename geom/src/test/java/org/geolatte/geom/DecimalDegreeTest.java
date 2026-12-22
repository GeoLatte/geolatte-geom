package org.geolatte.geom;

import org.junit.Test;

import static org.geolatte.geom.DecimalDegree.parseDMSLat;
import static org.geolatte.geom.DecimalDegree.parseDMSLon;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * Created by Karel Maesen, Geovise BVBA on 21/07/17.
 */
public class DecimalDegreeTest {

    @Test
    public void testDMS(){
        assertEquals("4° 20' 30.00''E 50° 10' 20.00''N", DecimalDegree.DMS(4.341667, 50.172222));
    }

    @Test
    public void formatsWesternAndSouthernCoordinatesWithFractionalSeconds() {
        assertEquals("3° 30' 0.00''W 0° 7' 24.24''S", DecimalDegree.DMS(-3.5, -0.1234));
    }

    @Test
    public void formatsMixedHemispheresAtGeographicLimits() {
        assertEquals("180° 0' 0.00''E 90° 0' 0.00''S", DecimalDegree.DMS(180, -90));
        assertEquals("180° 0' 0.00''W 90° 0' 0.00''N", DecimalDegree.DMS(-180, 90));
    }

    @Test
    public void roundsOnEitherSideOfTheMinuteBoundary() {
        assertEquals("0° 0' 59.99''W 0° 1' 0.00''N",
                DecimalDegree.DMS(-59.994 / 3600, 59.996 / 3600));
    }

    @Test
    public void carriesRoundedSecondsIntoMinutesAndDegrees() {
        // 4.999999° = 4° 59′ 59.9964″. At two decimal places the seconds round to 60.00″,
        // carrying 59′ to 60′ and the longitude to 5°.
        // The latitude starts at 1° 0′ 59.999″, so the same rounding carries it to 1° 1′.
        assertEquals("5° 0' 0.00''E 1° 1' 0.00''N",
                DecimalDegree.DMS(4.999999, 1 + 59.999 / 3600));
    }

    @Test
    public void appliesHemisphereToTheWholeAngle() {
        assertEquals(-3.5, parseDMSLon("3° 30' 0.0'' W"), 0.0);
        assertEquals(-0.1234, parseDMSLat("0° 7' 24.24'' S"), 1e-12);
    }

    @Test
    public void testSecondsToRadians(){
        double oneDegree = Math.toRadians(1);
        assertEquals(oneDegree, DecimalDegree.secondsToRadians(3600), Math.ulp(oneDegree));
        assertEquals(-oneDegree, DecimalDegree.secondsToRadians(-3600), Math.ulp(oneDegree));
    }

    @Test
    public void testparseDMS(){
        G2D parsed = DecimalDegree.parseDMS("4 20' 30.00''E 50 10' 20.00''N");
        double longitude = 4 + (20 * 60 + 30) / 3600.0;
        double latitude = 50 + (10 * 60 + 20) / 3600.0;
        assertEquals(longitude, parsed.getLon(), Math.ulp(longitude));
        assertEquals(latitude, parsed.getLat(), Math.ulp(latitude));
    }

    @Test
    public void dmsRoundTripStaysWithinHalfAHundredthOfAnArcsecond() {
        double halfHundredthInDegrees = 0.005 / 3600;
        for (G2D input : new G2D[]{new G2D(-73.987654, 40.123456), new G2D(0.000001, -89.999999)}) {
            double lon = input.getLon();
            double lat = input.getLat();
            G2D parsed = DecimalDegree.parseDMS(DecimalDegree.DMS(lon, lat));
            assertEquals(lon, parsed.getLon(), halfHundredthInDegrees + Math.ulp(lon));
            assertEquals(lat, parsed.getLat(), halfHundredthInDegrees + Math.ulp(lat));
        }
    }

    @Test
    public void testParseDMSLat() {
        assertEquals( 50.172222, parseDMSLat("50 10' 20.00''N"), 0.00001);
        assertEquals(52.1561606, parseDMSLat("52°09'22.178''N"), 0.00001);
    }


    @Test
    public void testParseDMSLon() {
        assertEquals( 4.341667, parseDMSLon("4 20' 30.00''E"), 0.00001);

    }

    @Test
    public void preservesZeroHemispheres() {
        assertEquals("0° 0' 0.00''E 0° 0' 0.00''N", DecimalDegree.DMS(+0.0, +0.0));
        assertEquals("0° 0' 0.00''W 0° 0' 0.00''S", DecimalDegree.DMS(-0.0, -0.0));
        assertEquals("0° 0' 0.00''W 0° 0' 0.00''S", DecimalDegree.DMS(-1e-8, -1e-8));
        G2D parsed = DecimalDegree.parseDMS("0°0'0''W 0°0'0''S");
        assertEquals(Double.doubleToLongBits(-0.0), Double.doubleToLongBits(parsed.getLon()));
        assertEquals(Double.doubleToLongBits(-0.0), Double.doubleToLongBits(parsed.getLat()));
    }

    @Test
    public void normalizesEastLongitudesAbove180() {
        assertEquals("90° 0' 0.00''W 0° 0' 0.00''N", DecimalDegree.DMS(270, 0));
        assertEquals("0° 0' 0.00''E 0° 0' 0.00''N", DecimalDegree.DMS(360, 0));
        assertEquals(180, parseDMSLon("180°0'0''E"), 0);
        assertEquals(-180, parseDMSLon("180°0'0''W"), 0);
        assertEquals(Double.doubleToLongBits(+0.0), Double.doubleToLongBits(parseDMSLon("360°0'0''E")));
        G2D parsed = DecimalDegree.parseDMS("  270°15'0''E  90°0'0''S  ");
        assertEquals(-89.75, parsed.getLon(), 0);
        assertEquals(-90, parsed.getLat(), 0);
        assertEquals(-1e-16 / 3600, parseDMSLon("359°59'59.9999999999999999''E"), 0);
    }

    @Test
    public void rejectsOutOfRangeDecimalDegrees() {
        for (double lon : new double[]{Math.nextDown(-180d), Math.nextUp(360d), Double.NaN,
                Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> DecimalDegree.DMS(lon, 0));
        }
        for (double lat : new double[]{Math.nextDown(-90d), Math.nextUp(90d), Double.NaN,
                Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> DecimalDegree.DMS(0, lat));
        }
    }

    @Test
    public void rejectsOutOfRangeDmsFields() {
        for (String lon : new String[]{"360°0'0.001''E", "180°0'0.001''W", "181°0'0''W",
                "0°60'0''E", "0°0'60''E"}) {
            assertThrows(lon, IllegalArgumentException.class, () -> parseDMSLon(lon));
        }
        assertThrows(IllegalArgumentException.class, () -> parseDMSLat("90°0'0.01''N"));
        assertThrows(IllegalArgumentException.class, () -> parseDMSLat("90°1'0''S"));
    }

    @Test
    public void requiresCompleteAxisSpecificDmsInput() {
        for (String lon : new String[]{"", "1°2'3''N", "1°2'3''e", "1°2'''E",
                "1°2'1e2''E", "1°2'3''E junk"}) {
            assertThrows(lon, IllegalArgumentException.class, () -> parseDMSLon(lon));
        }
        assertThrows(IllegalArgumentException.class, () -> parseDMSLat("1°2'3''W"));
        assertThrows(IllegalArgumentException.class, () -> DecimalDegree.parseDMS("1°2'3''E"));
        assertThrows(IllegalArgumentException.class, () -> DecimalDegree.parseDMS("1°2'3''E 4°5'6''N junk"));
        assertThrows(NullPointerException.class, () -> DecimalDegree.parseDMS(null));
        assertThrows(NullPointerException.class, () -> parseDMSLon(null));
        assertThrows(NullPointerException.class, () -> parseDMSLat(null));
    }
}
