package org.geolatte.geom.crs.trans;

import org.geolatte.geom.Envelope;
import org.geolatte.geom.Position;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.List;
import java.util.function.Function;

/**
 * Computes the XY bounds of the four transformed corners of an envelope.
 * These bounds enclose the transformed rectangle when each output ordinate attains its
 * minimum and maximum at a corner, as for affine transformations. For a nonlinear
 * transformation, extrema along an edge or in the interior may lie outside the result.
 * An empty input yields an empty envelope in the destination CRS.
 */
public class EnvelopeTransform<P extends Position, Q extends Position> {

    private final TransformOperation<P, Q> operation;

    public EnvelopeTransform(TransformOperation<P, Q> operation) {
        this.operation = operation;
    }

    /** Returns the envelope of the forward-transformed corners in the operation's target CRS. */
    public Envelope<Q> forward(Envelope<P> envelope) {
        return transformCorners(envelope, operation::forward, operation.getTarget());
    }

    /** Returns the envelope of the reverse-transformed corners in the operation's source CRS. */
    public Envelope<P> reverse(Envelope<Q> envelope) {
        return transformCorners(envelope, operation::reverse, operation.getSource());
    }

    private static <S extends Position, T extends Position> Envelope<T> transformCorners(
            Envelope<S> envelope, Function<S, T> transform, CoordinateReferenceSystem<T> destination) {
        if (envelope.isEmpty()) return new Envelope<>(destination);

        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (S corner : List.of(envelope.lowerLeft(), envelope.upperLeft(), envelope.upperRight(), envelope.lowerRight())) {
            T transformed = transform.apply(corner);
            double x = transformed.getCoordinate(0);
            double y = transformed.getCoordinate(1);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        return new Envelope<>(minX, minY, maxX, maxY, destination);
    }
}
