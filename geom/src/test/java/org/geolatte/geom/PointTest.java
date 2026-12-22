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

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CrsRegistry;
import org.junit.Assert;
import org.junit.Test;

import static org.geolatte.geom.CrsMock.*;
import static org.geolatte.geom.builder.DSL.*;
import static org.junit.Assert.*;
/**
 * @author Karel Maesen, Geovise BVBA, 2011
 */
public class PointTest {

    private static final CoordinateReferenceSystem<C2D> l72 = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG( 31370);

    Point<C2D> point2D = point(crs, c(1, 2));
    Point<C3D> point3D;
    Point<C2DM> point2DM = point(crsM, cM(1, 2, 3));
    Point<C3DM> point3DM = point(crsZM, c(1, 2, 3, 4));
    Point<C2D> emptyPoint = new Point<>(crs);

	public PointTest() {
		point3D = point(crsZ, c(1, 2, -3));
	}

	@Test
    public void testGetX(){
        assertEquals(1, point2D.getPosition().getX(), Math.ulp(10d));
        assertEquals(1, point2DM.getPosition().getX(), Math.ulp(10d));
        assertEquals(1, point3D.getPosition().getX(), Math.ulp(10d));
        assertEquals(1, point3DM.getPosition().getX(), Math.ulp(10d));
    }

    @Test
    public void testGetY(){
        assertEquals(2, point2D.getPosition().getY(), Math.ulp(10d));
        assertEquals(2, point2DM.getPosition().getY(), Math.ulp(10d));
        assertEquals(2, point3D.getPosition().getY(), Math.ulp(10d));
        assertEquals(2, point3DM.getPosition().getY(), Math.ulp(10d));
    }

    @Test
    public void testGetZ(){
        assertEquals(-3, point3D.getPosition().getZ(), Math.ulp(10d));
        assertEquals(3, point3DM.getPosition().getZ(), Math.ulp(10d));
    }

    @Test
    public void testGetM(){
        assertEquals(3, point2DM.getPosition().getM(), Math.ulp(10d));
        assertEquals(4, point3DM.getPosition().getM(), Math.ulp(10d));
    }

    @Test
    public void testDimension(){
        assertEquals(0, point2D.getDimension());
    }

    @Test
    public void testGeometryType(){
        Assert.assertEquals(GeometryType.POINT, point3D.getGeometryType());
    }

    @Test
    public void testCoordinateDimension(){
        assertEquals(3, point3D.getCoordinateDimension());
        assertEquals(3, point2DM.getCoordinateDimension());
        assertEquals(2, point2D.getCoordinateDimension());
        assertEquals(4, point3DM.getCoordinateDimension());
        assertEquals(2, emptyPoint.getCoordinateDimension());
    }

    @Test
    public void testSrid(){
        assertEquals(-1, point2D.getSRID());
//        assertEquals(4326, emptyPoint3DM.getCoordinateReferenceSystem());
    }


    @Test
    public void testIsEmpty(){
        assertFalse(point2D.isEmpty());
        assertTrue(emptyPoint.isEmpty());
    }


    @Test
    public void emptyGeometryEqualityRequiresMatchingTypeAndCrs() {
        assertNotEquals(emptyPoint, new Polygon<>(crs));
        assertNotEquals(emptyPoint, new Point<>(l72));
        assertEquals(emptyPoint, new Point<>(crs));
    }

    @Test
    public void exactGeometryEqualityDistinguishesSignedZero() {
        assertNotEquals(point(crs, c(+0.0, 1)), point(crs, c(-0.0, 1)));
    }

    @Test
    public void missingMeasuresCompareEqualAndHashEqually() {
        var first = Geometry.forceToCrs(point2D, crsM);
        var second = Geometry.forceToCrs(point2D, crsM);
        assertEquals(Double.NaN, first.getPositionN(0).getM(), 0.0);
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void equalGeometriesHashIndependentlyOfPositionStorage() {
        var collection = new GeometryCollection<>(point2D, point(crs, c(3, 4)));
        var nestedLine = new LineString<>(collection.getPositions(), crs);
        var packedLine = linestring(crs, c(1, 2), c(3, 4));
        assertEquals(packedLine, nestedLine);
        assertEquals(packedLine.hashCode(), nestedLine.hashCode());

        var empty = new GeometryCollection<>(crs);
        var allEmpty = new GeometryCollection<>(emptyPoint);
        assertEquals(empty, allEmpty);
        assertEquals(empty.hashCode(), allEmpty.hashCode());
    }

    @Test
    public void testEqualsAndHashCode(){
        Point<C2D> test2D = point(crs, c(1, 2));
        assertEquals(point2D, test2D);
        assertEquals(point2D.hashCode() , test2D.hashCode());
        Point<C3D> test3D = point(crsZ, c(1, 2, -3));
        assertEquals(point3D, test3D);
        assertEquals(point3D.hashCode() , test3D.hashCode());
        Point<C2DM> test2DM = point(crsM, cM(1, 2, 3));

        assertEquals(point2DM, test2DM);
        assertEquals(point2DM.hashCode() , test2DM.hashCode());
        Point<C3DM> test3DM = point(crsZM, c(1, 2, 3, 4));
        assertEquals(point3DM, test3DM);
        assertEquals(point3DM.hashCode() , test3DM.hashCode());
        assertNotEquals(point2D, point(l72, c(1, 2)));
        assertNotEquals(point2D, point(crsZ, c(1, 2, 3)));
        assertNotEquals(point2D, point(crsM, cM(1, 2, 3)));
    }

    @Test
    public void toleranceUsesAxisRolesAndIncludesEachBoundary() {
        var eq = GeometryEquality.withinTolerance(1, 2, 4);
        assertTrue(eq.equals(point3DM, point(crsZM, c(2, 3, 5, 8))));
        assertFalse(eq.equals(point3DM, point(crsZM, c(2, 3, Math.nextUp(5d), 8))));
        assertTrue(eq.equals(point2DM, point(crsM, cM(2, 3, 7))));
        assertFalse(eq.equals(point2DM, point(crsM, cM(2, 3, Math.nextUp(7d)))));
        assertFalse(eq.equals(point2D, point(crs, c(Math.nextUp(2d), 3))));
        assertFalse(eq.equals(point2D, point(crs, c(2, Math.nextUp(3d)))));
    }

    @Test
    public void toleranceHandlesSignedZeroAndNonFiniteOptionalOrdinates() {
        var eq = GeometryEquality.withinTolerance(0);
        var first = point(crsZM, c(-0.0, 0, Double.NaN, Double.POSITIVE_INFINITY));
        var second = point(crsZM, c(+0.0, 0, Double.NaN, Double.POSITIVE_INFINITY));
        assertTrue(eq.equals(first, second));
        assertFalse(GeometryEquality.exact().equals(first, second));
        assertFalse(eq.equals(first, point(crsZM, c(0, 0, 1, Double.POSITIVE_INFINITY))));
        assertFalse(eq.equals(first, point(crsZM, c(0, 0, Double.NaN, Double.NEGATIVE_INFINITY))));
    }

    @Test
    public void invalidTolerancesAreRejectedAtConstruction() {
        for (double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> GeometryEquality.withinTolerance(invalid));
            assertThrows(IllegalArgumentException.class, () -> GeometryEquality.withinTolerance(0, invalid, 0));
            assertThrows(IllegalArgumentException.class, () -> GeometryEquality.withinTolerance(0, 0, invalid));
        }
    }

    @Test
    public void testPointEquality() {
        GeometryEquality exact = GeometryEquality.exact();
        assertEquals(point3DM, point(crsZM, c(1, 2, 3, 4)));
        assertTrue(exact.equals(point2D, point(crs, c(1, 2))));
        assertNotEquals(point2D, emptyPoint);
    }


    @Test
    public void testEqualsAndHashCodeOnEmptyPoints(){
        Point<C2D> empty1 = new Point<>(crs);
        Point<C2D> empty2 = new Point<>(crs);
        assertEquals(empty1, empty2);
        Point<C2D> empty3 = new Point<>(crs);
        assertEquals(empty1, empty3);
    }
}


