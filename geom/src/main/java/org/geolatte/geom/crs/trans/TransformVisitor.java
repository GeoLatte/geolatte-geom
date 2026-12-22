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

            ConvertingVisitor llv = new ConvertingVisitor(lineString.getPositions());
            lineString.getPositions().accept(llv);
            transformed.push(new LineString<>(llv.build(), operation.getTarget()));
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
                ConvertingVisitor llv = new ConvertingVisitor(ring.getPositions());
                ring.getPositions().accept(llv);
                rings[idx++] = new LinearRing<>(llv.build(), operation.getTarget());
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

    private class ConvertingVisitor implements LLAPositionVisitor {

        final private PositionSequenceBuilder<Q> builder;
        final private double[] coordinates;

        ConvertingVisitor(PositionSequence<P> source) {
            if (!Positions.getFactoryFor(operation.getSource()).equals(source.getPositionFactory())) {
                throw new IllegalArgumentException("Sequence is incompatible with the transform's source CRS");
            }
            builder = PositionSequenceBuilders.fixedSized(source.size(), operation.getTarget());
            int coordinateDimension =  operation.getTarget().getCoordinateDimension();
            coordinates = new double[coordinateDimension];
        }

        @Override
        public void visit(double[] inCoordinates) {
            operation.getOperation().forward(inCoordinates, coordinates);
            builder.add(coordinates);
        }

        PositionSequence<Q> build() {
            return builder.toPositionSequence();
        }
    }

}
