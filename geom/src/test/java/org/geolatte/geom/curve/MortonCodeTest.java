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
 * Copyright (C) 2010 - 2013 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.curve;

import org.geolatte.geom.C2D;
import org.geolatte.geom.C2DM;
import org.geolatte.geom.Envelope;
import org.geolatte.geom.Point;
import org.geolatte.geom.Polygon;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CrsRegistry;

import org.junit.Test;

import static org.geolatte.geom.builder.DSL.c;
import static org.geolatte.geom.builder.DSL.point;
import static org.geolatte.geom.builder.DSL.polygon;
import static org.geolatte.geom.builder.DSL.ring;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;

//import org.geolatte.geom.codec.Wkt;

/**
 * Unit test for {@link MortonCode}
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/21/13
 */
public class MortonCodeTest {

    CoordinateReferenceSystem<C2D> crs = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370);

    Envelope<C2D> extent = new Envelope<>( new C2D( 0.0, 0.0 ), new C2D( 100.0, 100.0 ), crs );
    MortonContext<C2D> textLvl1 = new MortonContext<>( extent, 1 );
    MortonContext<C2D> textLvl2 = new MortonContext<>( extent, 2 );
    MortonCode<C2D> mcLevel1 = new MortonCode<>( textLvl1 );
    MortonCode<C2D> mcLevel2 = new MortonCode<>( textLvl2 );

    @Test
    public void depthZeroUsesTheRootForEveryPositionAndEnvelope() {
        MortonCode<C2D> code = new MortonCode<>(new MortonContext<>(extent, 0));
        assertEquals("", code.ofPosition(extent.upperRight()));
        assertEquals("", code.ofEnvelope(extent));
        assertEquals(extent, code.envelopeOf(""));
    }

    @Test
    public void deepCodesKeepBothAxesAndIncludeTheUpperEdges() {
        Envelope<C2D> unitSquare = new Envelope<>(0, 0, 1, 1, crs);
        for (int depth : new int[]{16, 17, 30, 31}) {
            MortonCode<C2D> code = new MortonCode<>(new MortonContext<>(unitSquare, depth));
            assertEquals("1".repeat(depth), code.ofPosition(c(0, 1)));
            assertEquals("2".repeat(depth), code.ofPosition(c(1, 0)));
            assertEquals("3".repeat(depth), code.ofPosition(c(1, 1)));
            assertEquals("3" + "0".repeat(depth - 1), code.ofPosition(c(0.5, 0.5)));

            double leafSize = Math.scalb(1.0, -depth);
            Envelope<C2D> lastLeaf = new Envelope<>(1 - leafSize, 1 - leafSize, 1, 1, crs);
            assertEquals(lastLeaf, code.envelopeOf("3".repeat(depth)));
            assertEquals("3".repeat(depth), code.ofEnvelope(lastLeaf));
            Envelope<C2D> lastFourLeaves = new Envelope<>(1 - 2 * leafSize, 1 - 2 * leafSize, 1, 1, crs);
            assertEquals("3".repeat(depth - 1), code.ofEnvelope(lastFourLeaves));
        }
    }

    @Test
    public void positionsOnBothSidesOfASplitBelongToTheirDecodedLeaf() {
        var code = new MortonCode<>(new MortonContext<>(new Envelope<>(-1, -1, 1, 1, crs), 31));
        for (double split : new double[]{-0.5, 0, 0.5}) {
            for (double x : new double[]{Math.nextDown(split), split, Math.nextUp(split)}) {
                for (double y : new double[]{Math.nextDown(split), split, Math.nextUp(split)}) {
                    C2D pos = c(x, y);
                    assertTrue(code.envelopeOf(code.ofPosition(pos)).contains(pos));
                }
            }
        }
        assertTrue(code.ofPosition(c(-1e-17, -0.5)).startsWith("0"));
        assertTrue(code.ofPosition(c(0, -0.5)).startsWith("2"));
        assertTrue(code.ofPosition(c(0, 0)).startsWith("3"));
    }

    @Test
    public void everyCellThroughDepthFourRoundTrips() {
        var code = new MortonCode<>(new MortonContext<>(extent, 4));
        assertEquals("", code.ofEnvelope(code.envelopeOf("")));
        for (int level = 1; level <= code.getMaxLength(); level++) {
            for (int index = 0; index < (1 << (2 * level)); index++) {
                String digits = Integer.toString(index, 4);
                String key = "0".repeat(level - digits.length()) + digits;
                assertEquals(key, code.ofEnvelope(code.envelopeOf(key)));
            }
        }
    }

    @Test
    public void envelopeCanTouchASplitButCannotCrossItWithinAChild() {
        var touching = new Envelope<>(3, 5, 50, 50, crs);
        assertEquals("0", mcLevel2.ofEnvelope(touching));
        assertEquals(new Envelope<>(0, 0, 50, 50, crs), mcLevel2.envelopeOf(mcLevel2.ofEnvelope(touching)));
        assertEquals("", mcLevel2.ofEnvelope(new Envelope<>(3, 5, Math.nextUp(50.0), 50, crs)));
    }

    @Test
    public void envelopesLyingOnASplitUseThePointTieRule() {
        assertEquals("2", mcLevel1.ofEnvelope(new Envelope<>(50, 0, 50, 50, crs)));
        assertEquals("1", mcLevel1.ofEnvelope(new Envelope<>(0, 50, 50, 50, crs)));
        assertEquals(mcLevel2.ofPosition(c(50, 50)), mcLevel2.ofEnvelope(new Envelope<>(50, 50, 50, 50, crs)));
    }

    @Test
    public void roundedSplitsPreserveOuterEdgesEvenWhenTheSumOverflows() {
        double max = Double.MAX_VALUE;
        double mid = Math.nextDown(max);
        double min = Math.nextDown(mid);
        var code = new MortonCode<>(new MortonContext<>(new Envelope<>(min, -1, max, 1, crs), 1));
        assertEquals("0", code.ofPosition(c(min, -1)));
        assertEquals("2", code.ofPosition(c(mid, -1)));
        assertEquals(new Envelope<>(mid, 0, max, 1, crs), code.envelopeOf("3"));
    }

    @Test
    public void rejectsEmptySpatialInputsAndMalformedDigits() {
        assertThrows(IllegalArgumentException.class, () -> mcLevel2.ofGeometry(new Point<>(crs)));
        assertThrows(IllegalArgumentException.class, () -> mcLevel2.ofPosition(new C2D()));
        assertThrows(IllegalArgumentException.class, () -> mcLevel2.ofEnvelope(new Envelope<>(crs)));
        for (String invalid : new String[]{",", "1,", "O", " ", "４"}) {
            assertThrows(IllegalArgumentException.class, () -> mcLevel2.envelopeOf(invalid));
        }
    }

    @Test
    public void testLevel1() {
        assertEquals("0", mcLevel1.ofPosition(new C2D(0, 0)));
        assertEquals("0", mcLevel1.ofPosition(new C2D(10, 49)));
        assertEquals("1", mcLevel1.ofPosition(new C2D(0, 50)));
        assertEquals("1", mcLevel1.ofPosition(new C2D(49, 50)));
        assertEquals("2", mcLevel1.ofPosition(new C2D(50, 0)));
        assertEquals("2", mcLevel1.ofPosition(new C2D(99, 49)));
        assertEquals("3", mcLevel1.ofPosition(new C2D(50, 50)));
        assertEquals("3", mcLevel1.ofPosition(new C2D(100, 100)));
    }

    @Test
    public void testLevel2() {
        assertEquals("00", mcLevel2.ofPosition(new C2D(0, 0)));
        assertEquals("01", mcLevel2.ofPosition(new C2D(10, 40)));
        assertEquals("02", mcLevel2.ofPosition(new C2D(30, 20)));
        assertEquals("03", mcLevel2.ofPosition(new C2D(45, 45)));

        assertEquals("10", mcLevel2.ofPosition(new C2D(10, 55)));
        assertEquals("11", mcLevel2.ofPosition(new C2D(10, 90)));
        assertEquals("12", mcLevel2.ofPosition(new C2D(49, 55)));
        assertEquals("13", mcLevel2.ofPosition(new C2D(49, 80)));

        assertEquals("20", mcLevel2.ofPosition(new C2D(50, 0)));
        assertEquals("21", mcLevel2.ofPosition(new C2D(74, 30)));
        assertEquals("22", mcLevel2.ofPosition(new C2D(76, 24)));
        assertEquals("23", mcLevel2.ofPosition(new C2D(76, 49)));

        assertEquals("30", mcLevel2.ofPosition(new C2D(50, 50)));
        assertEquals("31", mcLevel2.ofPosition(new C2D(74, 76)));
        assertEquals("32", mcLevel2.ofPosition(new C2D(76, 74)));
        assertEquals("33", mcLevel2.ofPosition(new C2D(76, 79)));

    }

    @Test
    public void testPolygonLevel2() {
        Polygon<C2D> pg = polygon(ring(crs, c(10, 10), c(10, 40), c(40, 40), c(40, 10), c(10, 10)));
        assertEquals("0", mcLevel2.ofGeometry(pg));

        pg = polygon(ring(crs, c(60, 60), c(60, 90), c(90, 90), c(90, 60), c(60, 60)));
        assertEquals("3", mcLevel2.ofGeometry(pg));

        pg = polygon(ring(crs, c(10, 10), c(10, 90), c(90, 90), c(90, 10), c(10, 10)));
        assertTrue(mcLevel2.ofGeometry(pg).isEmpty());

    }

    @Test
    public void testPointAndPositionGetSameMortonCode() {
        C2D pos = new C2D(0, 0);
        Point<C2D> pnt = new Point<>( pos, crs );
        assertEquals(mcLevel2.ofGeometry(pnt), mcLevel2.ofPosition(pos));

        pos = new C2D(10, 55);
        pnt = new Point<>( pos, crs );
        assertEquals(mcLevel2.ofGeometry(pnt), mcLevel2.ofPosition(pos));

        pos = new C2D(76, 24);
        pnt = new Point<>( pos, crs );
        assertEquals(mcLevel2.ofGeometry(pnt), mcLevel2.ofPosition(pos));

        pos = new C2D(76, 79);
        pnt = new Point<>( pos, crs );
        assertEquals(mcLevel2.ofGeometry(pnt), mcLevel2.ofPosition(pos));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testInvalidCoordinateWrongCrsIdOfGeometry() {
        CoordinateReferenceSystem<C2D> lFrN = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(27562);
        mcLevel1.ofGeometry(point(lFrN, c(1, 1)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testInvalidPositionClass() {
        mcLevel1.ofPosition(new C2DM(1, 1, 3));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testInvalidCoordinateToRightOfExtentPosition() {
        mcLevel1.ofPosition(new C2D(101, 101));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testInvalidCoordinateToRightOfExtentGeometry() {
        mcLevel1.ofGeometry(point(crs, c(101, 101)));
    }

    @Test
    public void testMCReturnsMaxLength() {
        assertEquals(1, mcLevel1.getMaxLength());
        assertEquals(2, mcLevel2.getMaxLength());
    }

    @Test
    public void testEnvelopeOfMortonCodeLevel1() {
        assertEquals( new Envelope<>( new C2D( 0.0, 0.0 ), new C2D( 100.0, 100.0 ), crs ), mcLevel2.envelopeOf( ""));
        assertEquals( new Envelope<>( new C2D( 0.0, 0.0 ), new C2D( 50.0, 50.0 ), crs ), mcLevel2.envelopeOf( "0"));
        assertEquals( new Envelope<>( new C2D( 0.0, 50.0 ), new C2D( 50.0, 100.0 ), crs ), mcLevel2.envelopeOf( "1"));
        assertEquals( new Envelope<>( new C2D( 50.0, 0.0 ), new C2D( 100.0, 50.0 ), crs ), mcLevel2.envelopeOf( "2"));
        assertEquals( new Envelope<>( new C2D( 50.0, 50.0 ), new C2D( 100.0, 100.0 ), crs ), mcLevel2.envelopeOf( "3"));
    }

    @Test
    public void testEnvelopeOfMortonCodeLevel2() {
        assertEquals( new Envelope<>( new C2D( 0.0, 0.0 ), new C2D( 25.0, 25.0 ), crs ), mcLevel2.envelopeOf( "00"));
        assertEquals( new Envelope<>( new C2D( 25.0, 50.0 ), new C2D( 50.0, 75.0 ), crs ), mcLevel2.envelopeOf( "12"));
        assertEquals( new Envelope<>( new C2D( 50.0, 25.0 ), new C2D( 75.0, 50.0 ), crs ), mcLevel2.envelopeOf( "21"));
        assertEquals( new Envelope<>( new C2D( 75.0, 75.0 ), new C2D( 100.0, 100.0 ), crs ), mcLevel2.envelopeOf( "33"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testEnvelopeOfMCOnNullParameter() {
        mcLevel2.envelopeOf(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testEnvelopeOfMCOnToLongMortonCode() {
        mcLevel2.envelopeOf("123");
    }

    @Test(expected = IllegalArgumentException.class)
    public void testEnvelopeOfMCInvalidMortonCode() {
        mcLevel2.envelopeOf("42");
    }

    //test code for bug
    @Test
    public void testMortonCodeShouldNotReturnEmptyString() {
        Point<C2D> geom = point(CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370), c(-87.064293,33.087386));
        MortonCode<C2D> mortonCode = new MortonCode<>( new MortonContext<>(
				new Envelope<>(
						-140.0,
						15,
						-40.0,
						50.0,
						crs
				), 8
		));
        assertEquals(mortonCode.ofGeometry(geom), mortonCode.ofPosition(geom.getPosition()));
    }


}
