package org.geolatte.geom.codec.db.oracle;

import org.geolatte.geom.LLAPositionVisitors;
import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.List;

import static org.geolatte.geom.PositionSequenceBuilders.fixedSized;

abstract class Element {
    //Combination of SDO_ETYPE and SDO_INTERPRETATION
    final private ElementType elementType;

    final Linearizer linearizer = new Linearizer();

    Element(ElementType elementType) {
        this.elementType = elementType;
    }

    ElementType getElementType() {
        return elementType;
    }

    abstract boolean isCompound();

    boolean isCircle() {
        return this.elementType.isCircle();
    }

    boolean isRect() {
        return this.elementType.isRect();
    }

    boolean isExteriorRing() {
        return this.elementType.isExteriorRing();
    }

    boolean isInteriorRing(){
        return this.elementType.isInteriorRing();
    }

    abstract <P extends Position> PositionSequence<P> linearizedPositions(SDOGType gtype, CoordinateReferenceSystem<P> crs);
}

class SimpleElement extends Element {
    //array with all ordinates for this elements AFTER linearisation
    final private Double[] ordinates;

    public SimpleElement(ElementType elementType, Double[] ordinates) {
        super(elementType);
        this.ordinates = ordinates;
    }

    boolean hasArcSegments() {
        return this.getElementType().hasArcSegment();
    }

    @Override
    boolean isCompound() {
        return false;
    }

    @Override
    <P extends Position> PositionSequence<P> linearizedPositions(SDOGType gtype, CoordinateReferenceSystem<P> crs) {
        PositionSequence<P> positions = toPositions(this.ordinates, gtype, crs);
        if (isCircle() || hasArcSegments()) {
            return this.linearizer.linearize(positions, isCircle());
        }

        //todo -- Can this be optimized??
        if (isRect()) {
            P lowerLeft = positions.first();
            P upperRight = positions.last();
            Envelope<P> env = new Envelope<>(lowerLeft, upperRight, crs);
            if (isExteriorRing()) {
                return fixedSized(5, crs)
                        .add(env.lowerLeft())
                        .add(env.lowerRight())
                        .add(env.upperRight())
                        .add(env.upperLeft())
                        .add(env.lowerLeft()).toPositionSequence();
            } else {
                return fixedSized(5, crs)
                        .add(env.lowerLeft())
                        .add(env.upperLeft())
                        .add(env.upperRight())
                        .add(env.lowerRight())
                        .add(env.lowerLeft()).toPositionSequence();
            }
        }
        return positions;
    }

    protected <P extends Position> PositionSequence<P> toPositions(Double[] ordinates, SDOGType gtype, CoordinateReferenceSystem<P> crs) {
        final int dim = gtype.getDimension();
        int numPos = ordinates.length / dim;

        PositionSequenceBuilder<P> sequenceBuilder = fixedSized(numPos, crs);

        final int zDim = gtype.getZDimension() - 1;
        final int lrsDim = gtype.getLRSDimension() - 1;

        double[] buffer = new double[dim];
        for (int posIdx = 0; posIdx < numPos; posIdx++) {
            int offset = posIdx * dim;
            buffer[0] = ordinate(ordinates[offset]);
            buffer[1] = ordinate(ordinates[offset + 1]);
            if (zDim > 0) buffer[2] = ordinate(ordinates[offset + zDim]);
            if (lrsDim > 0) buffer[dim - 1] = ordinate(ordinates[offset + lrsDim]);
            sequenceBuilder.add(buffer);
        }
        return sequenceBuilder.toPositionSequence();
    }

    private static double ordinate(Double value) {
        return value == null ? Double.NaN : value;
    }

}

class CompoundElement extends Element {
    final private List<Element> subelements;

    public CompoundElement(ElementType elementType, List<Element> subelements) {
        super(elementType);
        this.subelements = subelements;
    }

    @Override
    boolean isCompound() {
        return true;
    }

    List<Element> getSubelements() {
        return subelements;
    }

    @Override
    <P extends Position> PositionSequence<P> linearizedPositions(SDOGType gtype, CoordinateReferenceSystem<P> crs) {
        PositionSequenceBuilder<P> builder = PositionSequenceBuilders.variableSized(crs);
        LLAPositionVisitor visitor = LLAPositionVisitors.mkCombiningVisitor(builder);
        for (Element el : getSubelements()) {
            el.linearizedPositions(gtype, crs).accept(visitor);
        }
        return builder.toPositionSequence();
    }
}
