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
 * Copyright (C) 2010 - 2011 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import org.geolatte.geom.builder.DSL;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.junit.Test;

import java.util.NoSuchElementException;

import static org.geolatte.geom.PositionSequenceBuilders.variableSized;
import static org.geolatte.geom.builder.DSL.point;
import static org.junit.Assert.*;

/**
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 12/9/11
 */
public class PolygonTest {

    private static final CoordinateReferenceSystem<C2D> crs = CoordinateReferenceSystems.PROJECTED_2D_METER;


    PositionSequence<C2D> shellPoints = variableSized(C2D.class).add(0, 0).add(10, 0).add(10, 10).add( 0, 10).add( 0, 0).toPositionSequence();
    PositionSequence<C2D> innerPoints = variableSized(C2D.class).add(1, 1).add( 9, 1).add(9, 9).add(1, 9).add( 1, 1).toPositionSequence();

    PositionSequence<C2D> shellPoints2 = variableSized(C2D.class).add(0, 0).add(10, 0).add(10, 10).add(0, 10).add(0, 0).toPositionSequence();
    PositionSequence<C2D> innerPoints2 = variableSized(C2D.class).add(1, 1).add( 9, 1).add( 9, 9).add( 1, 9).add( 1, 1).toPositionSequence();

    PositionSequence<C2D> shellPoints3 = variableSized(C2D.class).add(1, 1).add(10, 0).add(10, 10).add(0, 10).add(1, 1).toPositionSequence();


    @Test
    public void ringIteratorThrowsWhenExhausted() {
        var shell = new LinearRing<>(shellPoints, crs);
        var hole = new LinearRing<>(innerPoints, crs);
        var rings = new Polygon<>(shell, hole).iterator();
        assertSame(shell, rings.next());
        assertSame(hole, rings.next());
        assertFalse(rings.hasNext());
        assertThrows(NoSuchElementException.class, rings::next);
    }

    @Test
    public void emptyPolygonIteratorThrowsOnFirstNext() {
        var rings = new Polygon<>(crs).iterator();
        assertThrows(NoSuchElementException.class, rings::next);
    }

    @Test
    public void emptySequenceCreatesAnEmptyPolygonInTheSuppliedCrs() {
        var positions = variableSized(C3DM.class).toPositionSequence();
        var polygon = new Polygon<>(positions, CrsMock.crsZM);
        assertEquals(new Polygon<>(CrsMock.crsZM), polygon);
        assertEquals(CrsMock.crsZM, polygon.getCoordinateReferenceSystem());
        assertEquals(4, polygon.getCoordinateDimension());
        assertEquals(0, polygon.getNumGeometries());
        assertTrue(polygon.getExteriorRing().isEmpty());
    }

    @Test
    public void nonEmptySequenceMustFormASingleExteriorRing() {
        var shell = new LinearRing<>(shellPoints, crs);
        var polygon = new Polygon<>(shellPoints, crs);
        assertEquals(shell, polygon.getExteriorRing());
        assertEquals(1, polygon.getNumGeometries());
        assertEquals(0, polygon.getNumInteriorRing());

        var open = variableSized(C2D.class).add(0, 0).add(1, 0).add(1, 1).add(0, 1).toPositionSequence();
        var tooShort = variableSized(C2D.class).add(0, 0).add(1, 0).add(0, 0).toPositionSequence();
        assertThrows(IllegalArgumentException.class, () -> new Polygon<>(open, crs));
        assertThrows(IllegalArgumentException.class, () -> new Polygon<>(tooShort, crs));
    }

    @Test
    public void testEmptyRingsThrowIllegalArgumentException(){
        try {
            LinearRing<C2D> shell = new LinearRing<>( crs );
            new Polygon<>(shell);
            fail("Polygon with empty shell should throw IllegalArgumentException.");
        } catch(IllegalArgumentException _){}

        try {
            LinearRing<C2D> shell = new LinearRing<>( shellPoints, crs );
            LinearRing<C2D> emptyInner = new LinearRing<>( crs );
            new Polygon<>(shell, emptyInner);
            fail("Polygon with empty inner ring should throw IllegalArgumentException.");
        } catch(IllegalArgumentException _){}
    }

    @Test
    public void testPolygonEquality() {
        LinearRing<C2D> shell = new LinearRing<>( shellPoints, crs );
        LinearRing<C2D> inner = new LinearRing<>( innerPoints, crs );
        Polygon<C2D> polygon1 = new Polygon<>(shell, inner);

        shell = new LinearRing<>( shellPoints2, crs );
        inner = new LinearRing<>( innerPoints2, crs );
        Polygon<C2D> polygon2 = new Polygon<>(shell, inner);

        shell = new LinearRing<>( shellPoints3, crs);
        Polygon<C2D> polygon3 = new Polygon<>(shell, inner);

        assertTrue(new GeometryPositionEquality().equals(null, null));
		assertNotEquals( null, polygon1 );

		assertEquals( polygon1, polygon2 );
		assertEquals( polygon2, polygon1 );

		assertNotEquals( polygon1, polygon3 );
		assertNotEquals( polygon3, polygon1 );

		assertNotEquals( polygon1, point( crs, DSL.c( 1, 2 ) ) );

    }


}
