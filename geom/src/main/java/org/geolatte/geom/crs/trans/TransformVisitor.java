package org.geolatte.geom.crs.trans;

import org.geolatte.geom.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Stack;

/**
 * Created by Karel Maesen, Geovise BVBA on 2019-03-27.
 */
public class TransformVisitor<P extends Position, Q extends Position> implements GeometryVisitor<P> {

    final private TransformOperation<P, Q> operation;
    private final Stack<Geometry<Q>> transformed = new Stack<>();

    public TransformVisitor(TransformOperation<P, Q> op) {
        this.operation = op;
    }

    /**
     * Reset state for a new visit
     */
    public void reset(){
        transformed.clear();
    }

    public TransformVisitor<Q,P> reversed(){
        return new TransformVisitor<>( this.operation.reversed());
    }

    @Override
    public void visit(Point<P> point) {
        if (point.isEmpty()) {
            this.transformed.push(new Point<>(operation.getTarget()));
        } else {
            transformed.push(new Point<>(operation.forward(point.getPosition()), operation.getTarget()));
        }
    }

    @Override
    public void visit(LineString<P> lineString) {

        if (lineString.isEmpty()) {
            transformed.push(new LineString<>(operation.getTarget()));
        } else {

            transformed.push(new LineString<>(transform(lineString.getPositions()), operation.getTarget()));
        }

    }

    @Override
    public void visit(Polygon<P> polygon) {
        if (polygon.isEmpty()) {
            transformed.push(new Polygon<>(operation.getTarget()));
        } else {
            LinearRing<Q>[] rings = (LinearRing<Q>[]) new LinearRing[polygon.getNumInteriorRing()+1];
            int idx = 0;
            for (LinearRing<P> ring: polygon.components()) {
                rings[idx++] = new LinearRing<>(transform(ring.getPositions()), operation.getTarget());
            }
            transformed.push(Geometries.mkPolygon(rings));
        }
    }

    @Override
    public <G extends Geometry<P>> void visit(AbstractGeometryCollection<P, G> collection) {
        transformed.push(null); //add NULL marker
    }

    @Override
    public <G extends Geometry<P>> void endVisit(AbstractGeometryCollection<P, G> collection) {
        List<Geometry<Q>> parts = new ArrayList<>();
        while ( !transformed.isEmpty() ) {
            Geometry<Q> popped = transformed.pop();
            if (popped == null) break;
            parts.add(popped);
        }
        Collections.reverse(parts);
        transformed.push(parts.isEmpty()
                ? Geometries.mkGeometry(collection.getClass(), operation.getTarget())
                : Geometries.mkGeometry(collection.getClass(), parts));
    }

    public Geometry<Q> getTransformed() {
            return transformed.pop();
    }

    private PositionSequence<Q> transform(PositionSequence<P> source) {
        if (!Positions.getFactoryFor(operation.getSource()).equals(source.getPositionFactory())) {
            throw new IllegalArgumentException("Sequence is incompatible with the transform's source CRS");
        }
        var target = operation.getTarget();
        var builder = PositionSequenceBuilders.fixedSized(source.size(), target);
        double[] output = new double[target.getCoordinateDimension()];
        source.forEachCoordinates(input -> {
            operation.getOperation().forward(input, output);
            builder.add(output);
        });
        return builder.toPositionSequence();
    }
}
