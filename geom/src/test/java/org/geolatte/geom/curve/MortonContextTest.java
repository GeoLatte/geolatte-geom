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

import org.geolatte.geom.Envelope;
import org.geolatte.geom.C2D;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CrsRegistry;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * Unit test for {@link MortonContext}
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/21/13
 */
public class MortonContextTest {

    CoordinateReferenceSystem<C2D> crs = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370);

    C2D p0 = new C2D(0, 0);
    C2D p1 = new C2D(10, 10);
    Envelope<C2D> envelope = new Envelope<>( p0, p1, crs );

    @Test
    public void rejectsEmptyDegenerateAndNonFiniteSpans() {
        assertThrows(IllegalArgumentException.class, () -> new MortonContext<>(new Envelope<>(crs), 0));
        for (var invalid : java.util.List.of(new Envelope<>(0, 0, 0, 1, crs),
                new Envelope<>(0, 0, 1, 0, crs), new Envelope<>(0, 0, 1, Double.POSITIVE_INFINITY, crs),
                new Envelope<>(-Double.MAX_VALUE, 0, Double.MAX_VALUE, 1, crs))) {
            assertThrows(IllegalArgumentException.class, () -> new MortonContext<>(invalid, 0));
        }
    }

    @Test
    public void requiresSufficientPrecisionOnBothAxes() {
        double max = 1.0;
        double middle = Math.nextDown(max);
        double min = Math.nextDown(middle);
        var narrow = new Envelope<>(0, min, 1, max, crs);
        var code = new MortonCode<>(new MortonContext<>(narrow, 1));
        assertEquals(new C2D(0.5, middle), code.envelopeOf("3").lowerLeft());
        assertThrows(IllegalArgumentException.class, () -> new MortonContext<>(narrow, 2));

        var tiny = new Envelope<>(0, 0, 3 * Double.MIN_VALUE, 1, crs);
        assertThrows(IllegalArgumentException.class, () -> new MortonContext<>(tiny, 2));
        var tinyCode = new MortonCode<>(new MortonContext<>(tiny, 1));
        assertEquals(new C2D(2 * Double.MIN_VALUE, 0.5), tinyCode.envelopeOf("3").lowerLeft());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeDepth() {
        new MortonContext<>(envelope, -1);
    }

    @Test
    public void subdivisionCountAndLeafSizeAreExactAtBoundaryDepths() {
        for (int depth : new int[]{0, 30, 31}) {
            MortonContext<C2D> context = new MortonContext<>(envelope, depth);
            assertEquals(1L << depth, context.getNumberOfDivisionsAlongAxis());
            assertEquals(Math.scalb(10.0, -depth), context.getLeafWidth(), 0.0);
            assertEquals(Math.scalb(10.0, -depth), context.getLeafHeight(), 0.0);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructorThrowsIllegalArgumentIfLevelExceedsLimit() {
		new MortonContext<>( envelope, 32 );
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructorThrowsIllegalArgumentExcOnNullExtent() {
		new MortonContext<>( null, 4 );
    }

    /**
     * Tests the properties of a MortonContext.
     */
    @Test
    public void testProperties() {
        MortonContext<C2D> context = new MortonContext<>( envelope, 3 );

        assertEquals(p0.getX(), context.getMinX(), 0.0);
        assertEquals(p0.getY(), context.getMinY(), 0.0);
        assertEquals(p1.getX(), context.getMaxX(), 0.0);
        assertEquals(p1.getY(), context.getMaxY(), 0.0);
        assertEquals(3, context.getDepth());
        assertEquals(1.25, context.getLeafHeight(), 0.0);
        assertEquals(1.25, context.getLeafWidth(), 0.0);
    }

}
