package org.geolatte.geom.crs.trans;

import org.geolatte.geom.C2D;
import org.geolatte.geom.C3DM;
import org.geolatte.geom.CrsMock;
import org.geolatte.geom.Envelope;
import org.geolatte.geom.G2D;
import org.junit.Test;

import static org.geolatte.geom.AssertHelpers.assertEquals;
import static org.geolatte.geom.builder.DSL.c;
import static org.geolatte.geom.builder.DSL.g;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WEB_MERCATOR;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.assertTrue;

/**
 * Created by Karel Maesen, Geovise BVBA on 2019-03-28.
 */
public class TestEnvelopeTransform {

    private final EnvelopeTransform<G2D, C2D> transform = new EnvelopeTransform<>( TransformOperations.from( WGS84, WEB_MERCATOR));

    private final EnvelopeTransform<C2D, C2D> rotated = new EnvelopeTransform<>(
            new DefaultTransformOperation<>(CrsMock.crs, WEB_MERCATOR, new ScaledRotation()));

    @Test
    public void forwardBoundsAllCornersOfRotatedSquare() {
        var result = rotated.forward(new Envelope<>(0, 0, 1, 1, CrsMock.crs));
        assertEquals(new Envelope<>(-1, 0, 1, 2, WEB_MERCATOR), result, 0);
        assertTrue(result.contains(c(1, 1)));
    }

    @Test
    public void reverseBoundsAllCornersOfRotatedSquare() {
        var result = rotated.reverse(new Envelope<>(0, 0, 1, 1, WEB_MERCATOR));
        assertEquals(new Envelope<>(0, -0.5, 1, 0.5, CrsMock.crs), result, 0);
        assertTrue(result.contains(c(0.5, -0.5)));
    }

    @Test
    public void emptyEnvelopesKeepTheDestinationCrsInBothDirections() {
        org.junit.Assert.assertEquals(new Envelope<>(WEB_MERCATOR), transform.forward(new Envelope<>(WGS84)));
        org.junit.Assert.assertEquals(new Envelope<>(WGS84), transform.reverse(new Envelope<>(WEB_MERCATOR)));
    }

    @Test
    public void transformingAnXYEnvelopeSupportsCompoundCoordinateSystems() {
        EnvelopeTransform<C3DM, C3DM> identity = new EnvelopeTransform<>(
                TransformOperations.from(CrsMock.MERCATOR_ZM, CrsMock.MERCATOR_ZM));
        var envelope = new Envelope<>(1, 2, 3, 4, CrsMock.MERCATOR_ZM);
        org.junit.Assert.assertEquals(envelope, identity.forward(envelope));
        org.junit.Assert.assertEquals(envelope, identity.reverse(envelope));
    }

    @Test
    public void testEnvelopeTransformForward(){
        Envelope<G2D> env = new Envelope<>(g(5, 50), g(6, 51), WGS84);
        Envelope<C2D> exp = new Envelope<> (c(556597.4539663679, 6446275.841017158),c(667916.9447596414, 6621293.722740163), WEB_MERCATOR);
        assertEquals(exp, transform.forward(env), 0.00001);
    }

    @Test
    public void testEnvelopeTransformReverse(){
        Envelope<C2D> env = new Envelope<> (c(556597.4539663679, 6446275.841017158),c(667916.9447596414, 6621293.722740163), WEB_MERCATOR);
        Envelope<G2D> exp = new Envelope<>(g(5, 50), g(6, 51), WGS84);
        assertEquals(exp, transform.reverse(env), 0.00001);
    }

    private static class ScaledRotation implements CoordinateOperation {
        @Override
        public int inCoordinateDimension() { return 2; }

        @Override
        public int outCoordinateDimension() { return 2; }

        @Override
        public boolean isReversible() { return true; }

        @Override
        public void forward(double[] in, double[] out) {
            out[0] = in[0] - in[1];
            out[1] = in[0] + in[1];
        }

        @Override
        public void reverse(double[] in, double[] out) {
            out[0] = (in[0] + in[1]) / 2;
            out[1] = (in[1] - in[0]) / 2;
        }
    }
}
