package org.geolatte.geom.cga.geographic;

import org.junit.Test;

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
