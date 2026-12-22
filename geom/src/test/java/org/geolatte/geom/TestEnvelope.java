package org.geolatte.geom;

import org.junit.Test;

import static org.geolatte.geom.CrsMock.*;
import static org.geolatte.geom.CrsMock.crs;
import static org.geolatte.geom.builder.DSL.c;
import static org.geolatte.geom.builder.DSL.cM;
import static org.geolatte.geom.builder.DSL.point;
import static org.junit.Assert.*;

/**
 * Created by Karel Maesen, Geovise BVBA on 10/08/16.
 */
public class TestEnvelope {

    Point<C2D> point2D = point(crs, c(1, 2));
    Point<C3D> point3D = point(crsZ, c(1, 2, -3));
    Point<C2DM> point2DM = point(crsM, cM(1, 2, 3));
    Point<C3DM> point3DM = point(crsZM, c(1, 2, 3, 4));


    @Test
    public void horizontalExtentAndFullBoxUseDifferentAxes() {
        var higher = point(crsZ, c(1, 2, 10));
        assertEquals(point3D.getEnvelope(), higher.getEnvelope());
        assertFalse(point3D.getBoundingBox().intersects(higher.getBoundingBox()));
        var missingMeasure = point(crsM, cM(1, 2, Double.NaN));
        assertEquals(point2DM.getEnvelope(), missingMeasure.getEnvelope());
        assertThrows(IllegalArgumentException.class, missingMeasure::getBoundingBox);
    }

    @Test
    public void emptyEnvelopeIsTheIdentityForUnionInItsCrs() {
        var empty = new Envelope<>(crs);
        var extent = point2D.getEnvelope();
        assertEquals(extent, empty.union(extent));
        assertEquals(extent, extent.union(empty));
        var otherCrs = new Envelope<>(MERCATOR);
        assertThrows(IllegalArgumentException.class, () -> empty.union(otherCrs));
        assertThrows(IllegalArgumentException.class, () -> empty.intersect(otherCrs));
        assertThrows(IllegalArgumentException.class, () -> empty.within(otherCrs));
        assertThrows(IllegalArgumentException.class, () -> empty.intersects(otherCrs));
    }

    @Test
    public void emptyIntersectionHasSameHashAsConstructedEmptyEnvelope() {
        var empty = new Envelope<>(crs);
        var first = new Envelope<>(0, 0, 1, 1, crs);
        var disjoint = new Envelope<>(5, 5, 6, 6, crs);
        var intersection = first.intersect(disjoint);

        assertEquals(empty, intersection);
        assertEquals(empty.hashCode(), intersection.hashCode());
    }

    @Test
    public void emptyEnvelopeHashIgnoresRemainingFiniteCoordinates() {
        var empty = new Envelope<>(crs);
        var partialNaN = new Envelope<>(Double.NaN, 1, 2, 3, crs);

        assertEquals(empty, partialNaN);
        assertEquals(empty.hashCode(), partialNaN.hashCode());
    }

    @Test
    public void testEnvelopeConstruction(){
        Envelope<C3DM> env = new Envelope<>(0,1,2,3,crsZM);
        C3DM ll = c(0, 1, 0, 0);
        C3DM ur = c(2, 3, 0, 0);
        assertEquals(ll, env.lowerLeft());
        assertEquals(ur, env.upperRight());
        assertEquals(c(0, 3, 0, 0), env.upperLeft());
        assertEquals(c(2, 1, 0, 0), env.lowerRight());
        assertArrayEquals(new double[]{0, 1, 2, 3}, env.toArray(), 0);
    }

    @Test
    public void testEquivalenceConstructionByPosition() {
        Envelope<C3DM> env = new Envelope<>(0,1,2,3,crsZM);
        C3DM ll = c(0, 1, 3, 9);
        C3DM ur = c(2, 3, 1, Double.NaN);
        Envelope<C3DM> env2 = new Envelope<>(ur, ll, crsZM);
        assertEquals(env, env2);
    }


    @Test
    public void testEnvelope() {
        assertEquals(new Envelope<>(1, 2, 1, 2, crs), point2D.getEnvelope());
        assertEquals(new Envelope<>(1, 2, 1, 2, crsZ), point3D.getEnvelope());
        assertEquals(new Envelope<>(1, 2, 1, 2, crsM), point2DM.getEnvelope());
        assertEquals(new Envelope<>(1, 2, 1, 2, crsZM), point3DM.getEnvelope());

    }

}
