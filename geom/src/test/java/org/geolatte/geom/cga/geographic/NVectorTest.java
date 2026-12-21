package org.geolatte.geom.cga.geographic;

import org.junit.Test;

import java.math.BigDecimal;
import java.util.SplittableRandom;

import static org.junit.Assert.*;

public class NVectorTest {

    @Test
    public void toVectorIsExactAtThePolesTheEquatorAndTheAntimeridian() {
        NVector north = NVector.of(37, 90);
        assertEquals(0, north.getX(), 0);
        assertEquals(0, north.getY(), 0);
        assertEquals(1, north.getZ(), 0);
        assertEquals(-1, NVector.of(-12, -90).getZ(), 0);
        assertEquals(0, NVector.of(123.4, 0).getZ(), 0);
        NVector east = NVector.of(180, 12.5), west = NVector.of(-180, 12.5);
        assertEquals(east.getX(), west.getX(), 0);
        assertEquals(east.getY(), west.getY(), 0);
        assertEquals(east.getZ(), west.getZ(), 0);
        NVector v = NVector.of(45, 10);
        assertEquals(v.getX(), v.getY(), 0);
    }

    @Test
    public void theVectorIsTheExactProductOfItsFactors() {
        SplittableRandom rnd = new SplittableRandom(5);
        int exact = 0;
        for (int i = 0; i < 20000; i++) {
            NVector v = i % 4 == 0 ? NVector.of(rnd.nextInt(-180, 181), rnd.nextInt(-90, 91))
                    : NVector.of(rnd.nextDouble(-180, 180), rnd.nextDouble(-90, 90));
            // the rounded components
            assertEquals(v.getR() * v.getC(), v.getX(), 0);
            assertEquals(v.getR() * v.getS(), v.getY(), 0);
            assertTrue(v.getR() >= 0);
            BigDecimal x = new BigDecimal(v.getR()).multiply(new BigDecimal(v.getC()));
            BigDecimal y = new BigDecimal(v.getR()).multiply(new BigDecimal(v.getS()));
            assertTrue(v.hasErrors());
            assertEquals(0, x.compareTo(new BigDecimal(v.getX()).add(new BigDecimal(v.getXError()))));
            assertEquals(0, y.compareTo(new BigDecimal(v.getY()).add(new BigDecimal(v.getYError()))));
            assertEquals(v.isExact(), v.getXError() == 0 && v.getYError() == 0);
            assertEquals(x.signum(), v.exact()[0].signum());
            assertEquals(x.doubleValue(), v.exact()[0].round(), 0);
            assertEquals(y.doubleValue(), v.exact()[1].round(), 0);
            assertEquals(v.getZ(), v.exact()[2].round(), 0);
            assertTrue(v.enclosure()[0].contains(v.getX()) && v.enclosure()[1].contains(v.getY()));
            assertTrue(v.enclosure()[0].hi() <= Math.nextUp(v.getX()) && v.enclosure()[0].lo() >= Math.nextDown(v.getX()));
            if (v.isExact()) exact++;
        }
        assertTrue(exact > 100 && exact < 10000);
        // positions with the same longitude have the same factors, whatever the latitude
        assertEquals(NVector.of(12.3, 45).getC(), NVector.of(12.3, -7).getC(), 0);
        assertEquals(NVector.of(12.3, 45).getS(), NVector.of(12.3, -7).getS(), 0);
        // on the equator and at the poles the products are exact
        assertTrue(NVector.of(12.3, 0).isExact());
        assertTrue(NVector.of(12.3, 90).isExact() && NVector.of(12.3, 90).isPole());
        assertFalse(NVector.of(12.3, 89).isPole());
        // a vector of components is its own factors
        NVector w = new NVector(0.3, -0.4, 0.5);
        assertTrue(w.isExact());
        assertEquals(1, w.getR(), 0);
        assertEquals(0.3, w.getC(), 0);
        assertEquals(-0.4, w.getS(), 0);
        assertTrue(new NVector(0, 0, -1).isPole());
        // a product that underflows has no representable error
        NVector small = NVector.of(1e-300, 45);
        assertFalse(small.hasErrors());
        assertFalse(small.isExact());
        assertTrue(small.sameFactors(NVector.of(1e-300, 45)));
        assertFalse(small.sameFactors(NVector.of(0, 45)));
        assertTrue(small.enclosure()[1].lo() < small.enclosure()[1].hi());
    }

    @Test
    public void carriedLongitudeAndLatitude() {
        NVector v = NVector.of(370.5, -12.25);
        assertTrue(v.hasLonLat());
        assertEquals(370.5, v.getLon(), 0);
        assertEquals(-12.25, v.getLat(), 0);
        NVector w = new NVector(v.getX(), v.getY(), v.getZ());
        assertFalse(w.hasLonLat());
        assertEquals(10.5, w.getLon(), 1e-13);
        assertEquals(-12.25, w.getLat(), 1e-13);
        assertNotEquals(v, w);
        assertEquals(v, NVector.of(370.5, -12.25));
        assertEquals(v.hashCode(), NVector.of(370.5, -12.25).hashCode());
    }

    @Test
    public void computedLongitudeIsNormalised() {
        assertEquals(180, new NVector(-1, -0.0, 0).getLon(), 0);
        assertEquals(180, new NVector(-1, 0.0, 0).getLon(), 0);
        assertEquals(Double.doubleToLongBits(0.0), Double.doubleToLongBits(new NVector(1, -0.0, 0).getLon()));
        assertEquals(90, new NVector(0, 2, 0).getLon(), 0);
        assertEquals(-90, new NVector(0, 0, -0.5).getLat(), 0);
        assertEquals(45, new NVector(1, 1, 0).getLon(), 0);
    }

    @Test
    public void roundTripIsWithinAFewUlps() {
        SplittableRandom rnd = new SplittableRandom(9);
        for (int i = 0; i < 100000; i++) {
            double lon = rnd.nextDouble(-180, 180), lat = rnd.nextDouble(-89, 89);
            NVector v = NVector.of(lon, lat);
            assertEquals(lon, NVector.toLongitude(v.getX(), v.getY()), 8 * Math.ulp(180.0));
            assertEquals(lat, NVector.toLatitude(v.getX(), v.getY(), v.getZ()), 8 * Math.ulp(90.0));
        }
    }

    @Test
    public void invalidInput() {
        for (double[] ll : new double[][]{{0, 90.000001}, {0, -91}, {Double.NaN, 0}, {0, Double.NaN},
                {Double.POSITIVE_INFINITY, 0}}) {
            assertThrows(IllegalArgumentException.class, () -> NVector.of(ll[0], ll[1]));
        }
        for (double[] c : new double[][]{{0, 0, 0}, {3, 0, 0}, {0.1, 0, 0}, {Double.NaN, 1, 0},
                {1, Double.POSITIVE_INFINITY, 0}}) {
            assertThrows(IllegalArgumentException.class, () -> new NVector(c[0], c[1], c[2]));
        }
        assertEquals(0.25, new NVector(0.25, 0, 0).getX(), 0);
        assertEquals(-2, new NVector(0, -2, 1e-300).getY(), 0);
    }
}
